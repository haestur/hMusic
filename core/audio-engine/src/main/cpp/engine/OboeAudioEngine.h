#pragma once

#include "decoder/FFmpegDecoder.h"
#include "dsp/DspPipeline.h"
#include "dsp/LockFreeRingBuffer.h"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <oboe/Oboe.h>
#include <thread>

namespace haudio {

class OboeAudioEngine final : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    OboeAudioEngine();
    ~OboeAudioEngine() override;

    OboeAudioEngine(const OboeAudioEngine&) = delete;
    OboeAudioEngine& operator=(const OboeAudioEngine&) = delete;

    bool openFd(int fd);
    bool play();
    void pause();
    bool seekTo(int64_t positionMs);
    void stop();
    void release();

    [[nodiscard]] int64_t getPositionMs() const noexcept;
    [[nodiscard]] int64_t getDurationMs() const noexcept;
    [[nodiscard]] bool isPlaying() const noexcept;
    [[nodiscard]] bool isTrackEnded() const noexcept;
    [[nodiscard]] DecodedStreamInfo getStreamInfo() const;
    [[nodiscard]] int32_t getOutputSampleRateHz() const noexcept;

    void updateDsp(
        bool eqEnabled,
        double preampDb,
        bool limiterEnabled,
        double balance,
        const double* bandGainsDb,
        std::size_t bandCount
    ) noexcept;

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    static constexpr std::size_t kRingBufferFrames = 65536; // ~1.36s stereo at 48kHz
    static constexpr std::size_t kCallbackChunkFrames = 256;

    bool openOboeStream(int32_t requestedSampleRateHz);
    void closeOboeStream();
    void startDecodeThread();
    void stopDecodeThread();
    void decodeLoop();
    void prefillRingBuffer();

    std::mutex controlMutex_;
    std::mutex decodeWakeMutex_;
    std::condition_variable decodeCv_;

    FFmpegDecoder decoder_;
    LockFreeRingBuffer<double> ringBuffer_{kRingBufferFrames * 2};
    DspPipeline dspPipeline_;
    std::shared_ptr<oboe::AudioStream> stream_;

    std::thread decodeThread_;
    std::atomic<bool> stopThreadRequested_{false};
    std::atomic<bool> hasTrack_{false};
    std::atomic<bool> isPlaying_{false};
    std::atomic<bool> decodeEof_{false};
    std::atomic<bool> trackEnded_{false};

    std::atomic<int32_t> outputSampleRateHz_{48000};
    std::atomic<int64_t> seekBaseMs_{0};
    std::atomic<int64_t> playedFrames_{0};
    std::atomic<int64_t> durationMs_{0};

    DecodedStreamInfo cachedStreamInfo_{};
};

} // namespace haudio
