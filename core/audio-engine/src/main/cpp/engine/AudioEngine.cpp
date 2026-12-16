#include "AudioEngine.h"

#include <algorithm>
#include <cstddef>

namespace haudio {

AudioEngine::~AudioEngine() {
    stop();
}

bool AudioEngine::start() {
    if (isPlaying_.load(std::memory_order_acquire)) {
        return true;
    }

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setDataCallback(this);

    const oboe::Result openResult = builder.openStream(stream_);
    if (openResult != oboe::Result::OK || !stream_) {
        stream_.reset();
        return false;
    }

    const oboe::Result startResult = stream_->requestStart();
    if (startResult != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        return false;
    }

    isPlaying_.store(true, std::memory_order_release);
    return true;
}

void AudioEngine::stop() {
    isPlaying_.store(false, std::memory_order_release);
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
}

bool AudioEngine::isPlaying() const noexcept {
    return isPlaying_.load(std::memory_order_acquire);
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* audioStream,
    void* audioData,
    int32_t numFrames
) {
    // Real-time audio callback: zero allocations, zero locks, zero I/O, zero JNI calls.
    if (!audioStream || !audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    const int32_t channelCount = audioStream->getChannelCount();
    const std::size_t sampleCount =
        static_cast<std::size_t>(numFrames) * static_cast<std::size_t>(std::max(1, channelCount));
    auto* output = static_cast<float*>(audioData);
    std::fill_n(output, sampleCount, 0.0f);

    return oboe::DataCallbackResult::Continue;
}

} // namespace haudio
