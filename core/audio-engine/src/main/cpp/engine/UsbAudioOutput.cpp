#include "engine/UsbAudioOutput.h"

#include <algorithm>
#include <array>
#include <cerrno>
#include <chrono>
#include <cstring>
#include <linux/usbdevice_fs.h>
#include <linux/usb/ch9.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <unistd.h>

namespace haudio {

namespace {

constexpr uint8_t kUacSetCur = 0x01;
constexpr uint8_t kUac2Cur = 0x01;
constexpr uint8_t kUacEndpointFreqControl = 0x01;
constexpr uint8_t kUac2ClockSampleFreqControl = 0x01;
constexpr uint8_t kUacFeatureVolumeControl = 0x02;

} // namespace

UsbAudioOutput::UsbAudioOutput(
    LockFreeRingBuffer<double>& sourceBuffer,
    DspPipeline& dspPipeline
)
    : sourceBuffer_(sourceBuffer),
      dspPipeline_(dspPipeline) {}

UsbAudioOutput::~UsbAudioOutput() {
    close();
}

bool UsbAudioOutput::open(const UsbDacEndpointConfig& config) {
    close();
    if (config.fd < 0 || config.maxPacketSize <= 0 || config.sampleRateHz <= 0) {
        return false;
    }

    const int dupFd = ::dup(config.fd);
    if (dupFd < 0) {
        return false;
    }

    config_ = config;
    config_.fd = dupFd;
    disconnected_.store(false, std::memory_order_release);

    int iface = config_.interfaceNumber;
    if (::ioctl(config_.fd, USBDEVFS_CLAIMINTERFACE, &iface) < 0) {
        ::close(config_.fd);
        config_.fd = -1;
        return false;
    }

    struct usbdevfs_setinterface setIface {};
    setIface.interface = static_cast<unsigned int>(config_.interfaceNumber);
    setIface.altsetting = static_cast<unsigned int>(config_.alternateSetting);
    if (::ioctl(config_.fd, USBDEVFS_SETINTERFACE, &setIface) < 0) {
        ::ioctl(config_.fd, USBDEVFS_RELEASEINTERFACE, &iface);
        ::close(config_.fd);
        config_.fd = -1;
        return false;
    }

    configureSampleRate();
    isOpen_.store(true, std::memory_order_release);
    return true;
}

bool UsbAudioOutput::configureSampleRate() {
    if (config_.fd < 0) {
        return false;
    }

    if (config_.isUac2 && config_.clockSourceId > 0) {
        std::array<uint8_t, 4> rateBytes{
            static_cast<uint8_t>(config_.sampleRateHz & 0xFF),
            static_cast<uint8_t>((config_.sampleRateHz >> 8) & 0xFF),
            static_cast<uint8_t>((config_.sampleRateHz >> 16) & 0xFF),
            static_cast<uint8_t>((config_.sampleRateHz >> 24) & 0xFF),
        };
        struct usbdevfs_ctrltransfer ctrl {};
        ctrl.bRequestType = USB_DIR_OUT | USB_TYPE_CLASS | USB_RECIP_INTERFACE;
        ctrl.bRequest = kUac2Cur;
        ctrl.wValue = static_cast<uint16_t>(kUac2ClockSampleFreqControl << 8);
        ctrl.wIndex = static_cast<uint16_t>((config_.clockSourceId << 8) | (config_.interfaceNumber & 0xFF));
        ctrl.wLength = 4;
        ctrl.timeout = 200;
        ctrl.data = rateBytes.data();
        return ::ioctl(config_.fd, USBDEVFS_CONTROL, &ctrl) >= 0;
    }

    // UAC 1.0 endpoint sampling rate control (3-byte LE frequency)
    std::array<uint8_t, 3> rateBytes{
        static_cast<uint8_t>(config_.sampleRateHz & 0xFF),
        static_cast<uint8_t>((config_.sampleRateHz >> 8) & 0xFF),
        static_cast<uint8_t>((config_.sampleRateHz >> 16) & 0xFF),
    };
    struct usbdevfs_ctrltransfer ctrl {};
    ctrl.bRequestType = USB_DIR_OUT | USB_TYPE_CLASS | USB_RECIP_ENDPOINT;
    ctrl.bRequest = kUacSetCur;
    ctrl.wValue = static_cast<uint16_t>(kUacEndpointFreqControl << 8);
    ctrl.wIndex = static_cast<uint16_t>(config_.endpointAddress);
    ctrl.wLength = 3;
    ctrl.timeout = 200;
    ctrl.data = rateBytes.data();
    return ::ioctl(config_.fd, USBDEVFS_CONTROL, &ctrl) >= 0;
}

bool UsbAudioOutput::setHardwareVolume(double normalizedVolume) {
    if (!isOpen() || config_.fd < 0 || config_.featureUnitId <= 0) {
        return false;
    }
    const double clamped = std::clamp(normalizedVolume, 0.0, 1.0);
    // Standard USB Audio Feature Unit volume: 1/256 dB steps, -64dB..0dB
    const double db = (clamped <= 1e-4) ? -128.0 : (-64.0 * (1.0 - clamped));
    const int16_t raw = static_cast<int16_t>(std::clamp(db * 256.0, -32768.0, 0.0));
    std::array<uint8_t, 2> volBytes{
        static_cast<uint8_t>(raw & 0xFF),
        static_cast<uint8_t>((raw >> 8) & 0xFF),
    };

    bool anyOk = false;
    for (int ch = 0; ch <= 2; ++ch) {
        struct usbdevfs_ctrltransfer ctrl {};
        ctrl.bRequestType = USB_DIR_OUT | USB_TYPE_CLASS | USB_RECIP_INTERFACE;
        ctrl.bRequest = kUacSetCur;
        ctrl.wValue = static_cast<uint16_t>((kUacFeatureVolumeControl << 8) | ch);
        ctrl.wIndex = static_cast<uint16_t>((config_.featureUnitId << 8) | (config_.interfaceNumber & 0xFF));
        ctrl.wLength = 2;
        ctrl.timeout = 100;
        ctrl.data = volBytes.data();
        if (::ioctl(config_.fd, USBDEVFS_CONTROL, &ctrl) >= 0) {
            anyOk = true;
        }
    }
    return anyOk;
}

bool UsbAudioOutput::start() {
    if (!isOpen() || disconnected_.load(std::memory_order_acquire)) {
        return false;
    }
    isStreaming_.store(true, std::memory_order_release);
    if (!ioThread_.joinable()) {
        stopRequested_.store(false, std::memory_order_release);
        ioThread_ = std::thread(&UsbAudioOutput::usbThreadLoop, this);
    }
    return true;
}

void UsbAudioOutput::pause() {
    isStreaming_.store(false, std::memory_order_release);
}

void UsbAudioOutput::close() {
    isStreaming_.store(false, std::memory_order_release);
    stopRequested_.store(true, std::memory_order_release);
    if (ioThread_.joinable()) {
        ioThread_.join();
    }
    if (config_.fd >= 0) {
        int iface = config_.interfaceNumber;
        ::ioctl(config_.fd, USBDEVFS_RELEASEINTERFACE, &iface);
        ::close(config_.fd);
        config_.fd = -1;
    }
    isOpen_.store(false, std::memory_order_release);
}

void UsbAudioOutput::usbThreadLoop() {
    constexpr std::size_t kUrbCount = 4;
    constexpr std::size_t kPacketsPerUrb = 8;

    const std::size_t bytesPerSample = (config_.bitDepth >= 32) ? 4 : ((config_.bitDepth >= 24) ? 3 : 2);
    const std::size_t frameSizeBytes = bytesPerSample * 2;
    const std::size_t framesPerPacket = std::max<std::size_t>(
        1,
        static_cast<std::size_t>(config_.sampleRateHz / 1000)
    );
    const std::size_t maxFramesPerPacket = static_cast<std::size_t>(config_.maxPacketSize) / frameSizeBytes;
    const std::size_t effectiveFramesPerPacket = std::min(framesPerPacket, std::max<std::size_t>(1, maxFramesPerPacket));
    const std::size_t packetBytes = effectiveFramesPerPacket * frameSizeBytes;
    const std::size_t urbBufferBytes = packetBytes * kPacketsPerUrb;

    const std::size_t urbStructBytes =
        sizeof(struct usbdevfs_urb) + kPacketsPerUrb * sizeof(struct usbdevfs_iso_packet_desc);

    std::vector<std::vector<uint8_t>> urbStorage(kUrbCount, std::vector<uint8_t>(urbStructBytes, 0));
    std::vector<std::vector<uint8_t>> payloadStorage(kUrbCount, std::vector<uint8_t>(urbBufferBytes, 0));
    std::vector<double> rawIn(effectiveFramesPerPacket * kPacketsPerUrb * 2, 0.0);
    std::vector<double> dspOut(effectiveFramesPerPacket * kPacketsPerUrb * 2, 0.0);

    auto fillUrbPayload = [&](std::size_t urbIndex) {
        auto& payload = payloadStorage[urbIndex];
        const std::size_t totalFrames = effectiveFramesPerPacket * kPacketsPerUrb;

        if (!isStreaming_.load(std::memory_order_acquire)) {
            std::fill(payload.begin(), payload.end(), 0);
            return;
        }

        const std::size_t wantedSamples = totalFrames * 2;
        const std::size_t popped = sourceBuffer_.pop(rawIn.data(), wantedSamples);
        const std::size_t poppedFrames = popped / 2;
        if (poppedFrames > 0) {
            pendingFramesPlayed_.fetch_add(static_cast<int64_t>(poppedFrames), std::memory_order_relaxed);
        }
        if (poppedFrames < totalFrames) {
            std::fill(rawIn.begin() + static_cast<std::ptrdiff_t>(poppedFrames * 2), rawIn.end(), 0.0);
        }

        dspPipeline_.processStereoDouble(rawIn.data(), dspOut.data(), totalFrames);

        uint8_t* dst = payload.data();
        for (std::size_t i = 0; i < totalFrames * 2; ++i) {
            if (bytesPerSample == 2) {
                const int16_t s16 = DspPipeline::quantizeInt16WithTpdf(dspOut[i], ditherRngState_);
                dst[0] = static_cast<uint8_t>(s16 & 0xFF);
                dst[1] = static_cast<uint8_t>((s16 >> 8) & 0xFF);
            } else if (bytesPerSample == 3) {
                const int32_t s24 = DspPipeline::quantizeInt24WithTpdf(dspOut[i], ditherRngState_);
                dst[0] = static_cast<uint8_t>(s24 & 0xFF);
                dst[1] = static_cast<uint8_t>((s24 >> 8) & 0xFF);
                dst[2] = static_cast<uint8_t>((s24 >> 16) & 0xFF);
            } else {
                const int32_t s24 = DspPipeline::quantizeInt24WithTpdf(dspOut[i], ditherRngState_);
                const int32_t s32 = s24 << 8;
                dst[0] = static_cast<uint8_t>(s32 & 0xFF);
                dst[1] = static_cast<uint8_t>((s32 >> 8) & 0xFF);
                dst[2] = static_cast<uint8_t>((s32 >> 16) & 0xFF);
                dst[3] = static_cast<uint8_t>((s32 >> 24) & 0xFF);
            }
            dst += bytesPerSample;
        }
    };

    for (std::size_t i = 0; i < kUrbCount; ++i) {
        auto* urb = reinterpret_cast<struct usbdevfs_urb*>(urbStorage[i].data());
        urb->type = USBDEVFS_URB_TYPE_ISO;
        urb->endpoint = static_cast<unsigned char>(config_.endpointAddress);
        urb->flags = USBDEVFS_URB_ISO_ASAP;
        urb->buffer = payloadStorage[i].data();
        urb->buffer_length = static_cast<int>(urbBufferBytes);
        urb->number_of_packets = static_cast<int>(kPacketsPerUrb);
        for (std::size_t p = 0; p < kPacketsPerUrb; ++p) {
            urb->iso_frame_desc[p].length = static_cast<unsigned int>(packetBytes);
        }
        fillUrbPayload(i);
        if (::ioctl(config_.fd, USBDEVFS_SUBMITURB, urb) < 0) {
            if (errno == ENODEV || errno == ESHUTDOWN || errno == EBADF) {
                disconnected_.store(true, std::memory_order_release);
                isStreaming_.store(false, std::memory_order_release);
            }
            return;
        }
    }

    while (!stopRequested_.load(std::memory_order_acquire)) {
        struct pollfd pfd {};
        pfd.fd = config_.fd;
        pfd.events = POLLOUT;
        const int ready = ::poll(&pfd, 1, 20);
        if (ready < 0) {
            if (errno == EINTR) continue;
            disconnected_.store(true, std::memory_order_release);
            break;
        }
        if (ready == 0) {
            continue;
        }

        void* reapedPtr = nullptr;
        if (::ioctl(config_.fd, USBDEVFS_REAPURBNDELAY, &reapedPtr) < 0) {
            if (errno == EAGAIN) continue;
            if (errno == ENODEV || errno == ESHUTDOWN || errno == EBADF) {
                disconnected_.store(true, std::memory_order_release);
                isStreaming_.store(false, std::memory_order_release);
                break;
            }
            continue;
        }

        auto* urb = static_cast<struct usbdevfs_urb*>(reapedPtr);
        if (urb == nullptr) continue;

        std::size_t urbIdx = 0;
        for (std::size_t i = 0; i < kUrbCount; ++i) {
            if (urbStorage[i].data() == reinterpret_cast<uint8_t*>(urb)) {
                urbIdx = i;
                break;
            }
        }

        fillUrbPayload(urbIdx);
        urb->status = 0;
        if (::ioctl(config_.fd, USBDEVFS_SUBMITURB, urb) < 0) {
            if (errno == ENODEV || errno == ESHUTDOWN || errno == EBADF) {
                disconnected_.store(true, std::memory_order_release);
                isStreaming_.store(false, std::memory_order_release);
            }
            break;
        }
    }

    for (std::size_t i = 0; i < kUrbCount; ++i) {
        auto* urb = reinterpret_cast<struct usbdevfs_urb*>(urbStorage[i].data());
        ::ioctl(config_.fd, USBDEVFS_DISCARDURB, urb);
    }
}

} // namespace haudio
