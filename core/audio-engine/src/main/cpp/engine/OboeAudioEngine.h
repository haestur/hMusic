#pragma once

#include "decoder/FFmpegDecoder.h"
#include "dsp/DspPipeline.h"
#include "dsp/LockFreeRingBuffer.h"
#include "engine/UsbAudioOutput.h"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <oboe/Oboe.h>
#include <string>
#include <thread>
#include <vector>

namespace haudio {

enum class EngineOutputMode : int32_t {
    System = 0,
    BitPerfect = 1,
    DirectUsbDac = 2,
};

class OboeAudioEngine final : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    OboeAudioEngine();
    ~OboeAudioEngine() override;

    OboeAudioEngine(const OboeAudioEngine&) = delete;
    OboeAudioEngine& operator=(const OboeAudioEngine&) = delete;

    bool openFd(int fd);
    bool openFdWithRange(int fd, int64_t cueStartMs, int64_t cueEndMs);
    bool queueNextFd(int fd, int64_t cueStartMs, int64_t cueEndMs);
    void clearNextFd();

    bool play();
    void pause();
    bool seekTo(int64_t positionMs);
    void stop();
    void release();

    void setOutputConfig(int32_t mode, int32_t androidDeviceId, bool exclusive);
    bool openUsbDac(const UsbDacEndpointConfig& config);
    void disconnectUsbDac();
    bool setUsbHardwareVolume(double normalizedVolume);

    void setGaplessEnabled(bool enabled) noexcept;
    void setCrossfadeMs(int32_t crossfadeMs) noexcept;
    void setSpeedPitch(double speed, double pitchSemitones) noexcept;

    [[nodiscard]] int64_t getPositionMs() const noexcept;
    [[nodiscard]] int64_t getDurationMs() const noexcept;
    [[nodiscard]] bool isPlaying() const noexcept;
    [[nodiscard]] bool isTrackEnded() const noexcept;
    [[nodiscard]] bool consumeGaplessTransition() noexcept;
    [[nodiscard]] bool isUsbDisconnected() const noexcept;
    [[nodiscard]] DecodedStreamInfo getStreamInfo() const;
    [[nodiscard]] int32_t getOutputSampleRateHz() const noexcept;
    [[nodiscard]] std::string getSignalPathDescription() const;
    [[nodiscard]] bool isUsingBitPerfectOutput() const noexcept;
    [[nodiscard]] bool isUsingUsbDac() const noexcept;

    void updateDsp(
        bool eqEnabled,
        double preampDb,
        bool limiterEnabled,
        double balance,
        const double* bandGainsDb,
        std::size_t bandCount
    ) noexcept;

    void updateDspExtended(
        bool peqEnabled,
        const PeqBandConfig* peqBands,
        std::size_t peqCount,
        bool crossfeedEnabled,
        double crossfeedLevel,
        double replayGainDb
    ) noexcept;

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    static constexpr std::size_t kRingBufferFrames = 65536;
    static constexpr std::size_t kCallbackChunkFrames = 256;

    bool openOboeStream(int32_t requestedSampleRateHz);
    void closeOboeStream();
    void startDecodeThread();
    void stopDecodeThread();
    void decodeLoop();
    void prefillRingBuffer();
    void processAndPushDecodedFrames(const std::vector<double>& decodedStereo, std::vector<double>& scratchResampled);
    void pullNextDecoderForGaplessOrCrossfade(std::vector<double>& currentStereo);

    std::mutex controlMutex_;
    std::mutex decodeWakeMutex_;
    std::condition_variable decodeCv_;

    FFmpegDecoder decoder_;
    FFmpegDecoder nextDecoder_;
    LockFreeRingBuffer<double> ringBuffer_{kRingBufferFrames * 2};
    DspPipeline dspPipeline_;
    UsbAudioOutput usbOutput_{ringBuffer_, dspPipeline_};
    std::shared_ptr<oboe::AudioStream> stream_;

    std::thread decodeThread_;
    std::atomic<bool> stopThreadRequested_{false};
    std::atomic<bool> hasTrack_{false};
    std::atomic<bool> hasNextTrack_{false};
    std::atomic<bool> gaplessTransitionPending_{false};
    std::atomic<bool> isPlaying_{false};
    std::atomic<bool> decodeEof_{false};
    std::atomic<bool> trackEnded_{false};

    std::atomic<int32_t> outputMode_{static_cast<int32_t>(EngineOutputMode::System)};
    std::atomic<int32_t> targetDeviceId_{0};
    std::atomic<bool> exclusiveMode_{false};
    std::atomic<bool> oboeBitPerfectActive_{false};
    std::atomic<bool> gaplessEnabled_{true};
    std::atomic<int32_t> crossfadeMs_{0};

    std::atomic<double> speed_{1.0};
    std::atomic<double> pitchSemitones_{0.0};
    double resampleCursor_{0.0};

    std::atomic<int32_t> outputSampleRateHz_{48000};
    std::atomic<int64_t> seekBaseMs_{0};
    std::atomic<int64_t> playedFrames_{0};
    std::atomic<int64_t> durationMs_{0};
    int64_t activeCueStartMs_{0};
    int64_t activeCueEndMs_{0};
    int64_t nextCueStartMs_{0};
    int64_t nextCueEndMs_{0};
    int64_t decodedFramesTotal_{0};
    int64_t crossfadeRemainingFrames_{0};
    int64_t crossfadeTotalFrames_{0};

    DecodedStreamInfo cachedStreamInfo_{};
    DecodedStreamInfo nextStreamInfo_{};
};

} // namespace haudio
