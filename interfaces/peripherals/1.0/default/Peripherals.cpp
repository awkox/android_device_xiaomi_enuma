/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "Peripherals.h"
#include <fstream>
#include <fcntl.h>
#include <unistd.h>
#include <dirent.h>
#include <errno.h>
#include <poll.h>
#include <string.h>
#include <string>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <linux/input.h>
#include <linux/netlink.h>

namespace vendor {
namespace xiaomi_enuma {
namespace peripherals {
namespace V1_0 {
namespace implementation {

Peripherals::Peripherals() : mKeyboardEnabled(false) {
    mStylusScanThread = std::thread([this]() { stylusScanLoop(); });
}

Peripherals::~Peripherals() {
    mStopping = true;
    if (mStylusScanThread.joinable()) {
        mStylusScanThread.join();
    }
}

Return<bool> Peripherals::setStylusCompatible(bool compatible) {
    std::lock_guard<std::mutex> lock(mStylusLock);

    const bool prevCompatible = mStylusCompatible;
    const bool prevKnown = mStylusCompatibleKnown;

    // Rescan to update the connection state before applying the setting.
    rescanStylusConnectedLocked();
    mStylusCompatible = compatible;
    mStylusCompatibleKnown = true;

    if (applyStylusStateLocked()) {
        LOG(INFO) << "Stylus compatibility setting applied " << compatible
                  << " (connected " << mStylusConnected << ")";
        return true;
    }

    // Restore the previous state if the driver rejects the update.
    // Settings will also restore the previous preference.
    mStylusCompatible = prevCompatible;
    mStylusCompatibleKnown = prevKnown;
    LOG(ERROR) << "Failed to update stylus state " << compatible;
    return false;
}

bool Peripherals::applyStylusStateLocked() {
    if (!mStylusCompatibleKnown) {
        // Wait for Settings to send the compatibility setting.
        // The driver retains its current state until then.
        return true;
    }

    int flag = (mStylusCompatible || mStylusConnected)
            ? FLAG_STYLUS_ENABLE : FLAG_STYLUS_DISABLE;
    int fd = open(TOUCH_DEV_PATH, O_RDWR);
    if (fd < 0) {
        LOG(ERROR) << "Failed to open " << TOUCH_DEV_PATH;
        return false;
    }

    int arg[2] = {TOUCH_STYLUS_MODE, flag};
    if (ioctl(fd, TOUCH_IOC_SETMODE, &arg) < 0) {
        LOG(ERROR) << "Failed to set stylus mode.";
        close(fd);
        return false;
    }
    close(fd);

    LOG(INFO) << "Stylus state applied " << (flag == FLAG_STYLUS_ENABLE);
    return true;
}

bool Peripherals::scanStylusConnected(bool* connected) {
    // Same vendor/product match the Settings InputDeviceListener used.
    DIR* dir = opendir("/dev/input");
    if (dir == nullptr) {
        // A scan failure is not evidence that the pen left: report it and
        // let the caller keep its previous observation.
        LOG(ERROR) << "Failed to open /dev/input: " << strerror(errno);
        return false;
    }

    bool found = false;
    struct dirent* entry;
    while (!found && (entry = readdir(dir)) != nullptr) {
        if (strncmp(entry->d_name, "event", 5) != 0) {
            continue;
        }

        std::string path = std::string("/dev/input/") + entry->d_name;
        int fd = open(path.c_str(), O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) {
            continue;
        }

        struct input_id id = {};
        if (ioctl(fd, EVIOCGID, &id) == 0 && id.vendor == 0x1915 &&
                (id.product == 0xEAEA || id.product == 0x4D81)) {
            found = true;
        }
        close(fd);
    }
    closedir(dir);
    *connected = found;
    return true;
}

void Peripherals::rescanStylusConnectedLocked() {
    bool scanned = false;
    if (scanStylusConnected(&scanned)) {
        mStylusConnected = scanned;
    } else {
        LOG(WARNING) << "Stylus scan failed, keeping previous connection state";
    }
}

static int createUeventSocket() {
    int fd = socket(AF_NETLINK, SOCK_DGRAM | SOCK_CLOEXEC | SOCK_NONBLOCK,
                    NETLINK_KOBJECT_UEVENT);
    if (fd < 0) {
        LOG(ERROR) << "Failed to open uevent socket: " << strerror(errno);
        return -1;
    }

    struct sockaddr_nl addr = {};
    addr.nl_family = AF_NETLINK;
    addr.nl_groups = 1;  // kobject uevent group
    if (bind(fd, reinterpret_cast<struct sockaddr*>(&addr),
            sizeof(addr)) < 0) {
        LOG(ERROR) << "Failed to bind uevent socket: " << strerror(errno);
        close(fd);
        return -1;
    }
    return fd;
}

void Peripherals::stylusScanLoop() {
    int backoffMs = 1000;

    while (!mStopping) {
        int fd = createUeventSocket();
        if (fd < 0) {
            // Retry socket creation instead of permanently stopping the watcher.
            interruptibleSleep(backoffMs);
            backoffMs = backoffMs * 2 > 30000 ? 30000 : backoffMs * 2;
            continue;
        }

        {
            std::lock_guard<std::mutex> lock(mStylusLock);
            rescanStylusConnectedLocked();
            applyStylusStateLocked();
        }

        int failures = 0;
        bool fatal = false;
        while (!mStopping) {
            struct pollfd pfd = {fd, POLLIN, 0};
            int ret = poll(&pfd, 1, 500);
            if (ret < 0) {
                if (errno == EINTR) {
                    continue;
                }
                // A transient error must not kill the watch for good: give up
                // only after a run of them.
                LOG(ERROR) << "uevent poll failed: " << strerror(errno);
                if (++failures < 5) {
                    continue;
                }
                fatal = true;
                break;
            }
            if (ret == 0) {
                continue;  // periodic wakeup so mStopping is observed
            }

            char buf[4096];
            ssize_t len = read(fd, buf, sizeof(buf));
            if (len < 0) {
                if (errno == EINTR || errno == EAGAIN) {
                    continue;
                }
                LOG(ERROR) << "uevent read failed: " << strerror(errno);
                if (++failures < 5) {
                    continue;
                }
                fatal = true;
                break;
            }
            failures = 0;
            backoffMs = 1000;  // an event proves the watch is healthy again
            if (len == 0) {
                continue;
            }

            // Input add/remove only; a full rescan of a handful of nodes
            // is cheaper than parsing uevent payloads.
            if (std::string(buf, len).find("SUBSYSTEM=input") ==
                    std::string::npos) {
                continue;
            }

            std::lock_guard<std::mutex> lock(mStylusLock);
            rescanStylusConnectedLocked();
            applyStylusStateLocked();
        }

        close(fd);

        if (!fatal) {
            break;  // mStopping
        }

        // Retry with a delay after repeated errors.
        interruptibleSleep(backoffMs);
        backoffMs = backoffMs * 2 > 30000 ? 30000 : backoffMs * 2;
    }
}

void Peripherals::interruptibleSleep(int ms) {
    // Check mStopping periodically while waiting.
    int elapsed = 0;
    while (!mStopping && elapsed < ms) {
        int slice = ms - elapsed > 500 ? 500 : ms - elapsed;
        poll(nullptr, 0, slice);
        elapsed += slice;
    }
}

Return<bool> Peripherals::isKeyboardEnabled() {
    LOG(INFO) << "isKeyboardEnabled " << mKeyboardEnabled;

    return mKeyboardEnabled;
}

Return<bool> Peripherals::setKeyboardEnable(bool enable) {
    // The cache cannot vouch for the hardware after a service restart.
    std::ofstream file(KEYBOARD_STATUS_PATH);
    if (!file.is_open()) {
        LOG(ERROR) << "Failed to open " << KEYBOARD_STATUS_PATH;
        return false;
    }
    file << (enable ? "enable_keyboard" : "disable_keyboard");
    if (file.fail()) {
        LOG(ERROR) << "Failed to write " << KEYBOARD_STATUS_PATH;
        file.close();
        return false;
    }
    file.close();

    LOG(INFO) << "Keyboard changed " << enable;
    mKeyboardEnabled = enable;
    return true;
}

Return<bool> Peripherals::isKeyboardConnected() {
    std::ifstream file(KEYBOARD_STATUS_PATH);
    if (!file.is_open()) {
        LOG(ERROR) << "Failed to open " << KEYBOARD_STATUS_PATH;
        return false;
    }

    std::string content;
    if (!std::getline(file, content)) {
        LOG(ERROR) << "Failed to read " << KEYBOARD_STATUS_PATH;
        file.close();
        return false;
    }
    file.close();

    LOG(INFO) << "keyboard state " << content;
    return content == "1";
}

}  // namespace implementation
}  // namespace V1_0
}  // namespace peripherals
}  // namespace xiaomi_enuma
}  // namespace vendor
