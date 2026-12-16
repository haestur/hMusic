#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <oboe/Oboe.h>

namespace haudio {

class AudioEngine final : public oboe::AudioStreamDataCallback {
public:
    AudioEngine() = default;
    ~AudioEngine() override;

    AudioEngine(const AudioEngine&) = delete;
    AudioEngine& operator=(const AudioEngine&) = delete;

    bool start();
    void stop();
    [[nodiscard]] bool isPlaying() const noexcept;

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames
    ) override;

private:
    std::shared_ptr<oboe::AudioStream> stream_;
    std::atomic<bool> isPlaying_{false};
};

} // namespace haudio
