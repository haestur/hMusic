#pragma once

#include "dsp/DspPipeline.h"
#include "dsp/LockFreeRingBuffer.h"

#include <atomic>
#include <cstdint>
#include <thread>
#include <vector>

namespace haudio {

struct UsbDacEndpointConfig {
    int fd = -1;
    int interfaceNumber = 0;
    int alternateSetting = 1;
    int endpointAddress = 0x01;
    int maxPacketSize = 192;
    int bitDepth = 24; // 16, 24, or 32
    int sampleRateHz = 48000;
    int clockSourceId = 0;
    int featureUnitId = 0;
    bool isUac2 = true;
    bool supportsRawDsd = false;
};

class UsbAudioOutput final {
public:
    UsbAudioOutput(LockFreeRingBuffer<double>& sourceBuffer, DspPipeline& dspPipeline);
    ~UsbAudioOutput();

    UsbAudioOutput(const UsbAudioOutput&) = delete;
    UsbAudioOutput& operator=(const UsbAudioOutput&) = delete;

    bool open(const UsbDacEndpointConfig& config);
    bool start();
    void pause();
    void close();

    bool setHardwareVolume(double normalizedVolume);

    [[nodiscard]] bool isOpen() const noexcept { return isOpen_.load(std::memory_order_acquire); }
    [[nodiscard]] bool isDisconnected() const noexcept { return disconnected_.load(std::memory_order_acquire); }
    [[nodiscard]] int32_t sampleRateHz() const noexcept { return config_.sampleRateHz; }
    [[nodiscard]] int32_t bitDepth() const noexcept { return config_.bitDepth; }
    [[nodiscard]] int64_t consumeFramesPlayed() noexcept {
        return pendingFramesPlayed_.exchange(0, std::memory_order_acq_rel);
    }
    [[nodiscard]] bool isStreaming() const noexcept { return isStreaming_.load(std::memory_order_acquire); }

private:
    bool configureSampleRate();
    void usbThreadLoop();

    LockFreeRingBuffer<double>& sourceBuffer_;
    DspPipeline& dspPipeline_;

    UsbDacEndpointConfig config_{};
    std::atomic<bool> isOpen_{false};
    std::atomic<bool> isStreaming_{false};
    std::atomic<bool> stopRequested_{false};
    std::atomic<bool> disconnected_{false};
    std::atomic<int64_t> pendingFramesPlayed_{0};
    std::thread ioThread_;
    uint64_t ditherRngState_{0x9E3779B97F4A7C15ULL};
};

} // namespace haudio
