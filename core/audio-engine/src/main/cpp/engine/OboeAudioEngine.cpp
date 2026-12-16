#include "engine/OboeAudioEngine.h"

#include <algorithm>
#include <array>
#include <chrono>
#include <vector>

namespace haudio {

OboeAudioEngine::OboeAudioEngine() {
    startDecodeThread();
}

OboeAudioEngine::~OboeAudioEngine() {
    release();
}

void OboeAudioEngine::startDecodeThread() {
    if (decodeThread_.joinable()) {
        return;
    }
    stopThreadRequested_.store(false, std::memory_order_release);
    decodeThread_ = std::thread(&OboeAudioEngine::decodeLoop, this);
}

void OboeAudioEngine::stopDecodeThread() {
    stopThreadRequested_.store(true, std::memory_order_release);
    decodeCv_.notify_all();
    if (decodeThread_.joinable()) {
        decodeThread_.join();
    }
}

bool OboeAudioEngine::openFd(int fd) {
    std::lock_guard<std::mutex> lock(controlMutex_);

    isPlaying_.store(false, std::memory_order_release);
    hasTrack_.store(false, std::memory_order_release);
    trackEnded_.store(false, std::memory_order_release);
    decodeEof_.store(false, std::memory_order_release);

    closeOboeStream();
    decoder_.close();
    ringBuffer_.reset();
    dspPipeline_.resetFilterStates();

    if (!decoder_.openFd(fd)) {
        return false;
    }

    cachedStreamInfo_ = decoder_.streamInfo();
    durationMs_.store(cachedStreamInfo_.durationMs, std::memory_order_release);
    seekBaseMs_.store(0, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);

    if (!openOboeStream(cachedStreamInfo_.sampleRateHz)) {
        decoder_.close();
        return false;
    }

    const int32_t actualRate = stream_ ? stream_->getSampleRate() : cachedStreamInfo_.sampleRateHz;
    outputSampleRateHz_.store(actualRate, std::memory_order_release);
    decoder_.configureOutputSampleRate(actualRate);
    dspPipeline_.setSampleRate(static_cast<double>(actualRate));

    hasTrack_.store(true, std::memory_order_release);
    prefillRingBuffer();
    return true;
}

bool OboeAudioEngine::openOboeStream(int32_t requestedSampleRateHz) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setAudioApi(oboe::AudioApi::Unspecified)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setSampleRate(requestedSampleRateHz)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    oboe::Result result = builder.openStream(stream_);
    if (result != oboe::Result::OK || !stream_) {
        stream_.reset();
        // Fallback without forced sample rate if hardware rejects exact rate
        oboe::AudioStreamBuilder fallbackBuilder;
        fallbackBuilder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::None)
            ->setSharingMode(oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(this)
            ->setErrorCallback(this);
        result = fallbackBuilder.openStream(stream_);
        if (result != oboe::Result::OK || !stream_) {
            stream_.reset();
            return false;
        }
    }
    return true;
}

void OboeAudioEngine::closeOboeStream() {
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
}

bool OboeAudioEngine::play() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    if (!hasTrack_.load(std::memory_order_acquire) || !stream_) {
        return false;
    }

    if (trackEnded_.load(std::memory_order_acquire)) {
        // Restart from beginning if user presses play after EOF
        stream_->requestPause();
        stream_->requestFlush();
        ringBuffer_.reset();
        decoder_.seekToMs(0);
        decodeEof_.store(false, std::memory_order_release);
        trackEnded_.store(false, std::memory_order_release);
        seekBaseMs_.store(0, std::memory_order_release);
        playedFrames_.store(0, std::memory_order_release);
        prefillRingBuffer();
    }

    const oboe::Result res = stream_->requestStart();
    if (res != oboe::Result::OK) {
        return false;
    }
    isPlaying_.store(true, std::memory_order_release);
    decodeCv_.notify_all();
    return true;
}

void OboeAudioEngine::pause() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    isPlaying_.store(false, std::memory_order_release);
    if (stream_) {
        stream_->requestPause();
    }
}

bool OboeAudioEngine::seekTo(int64_t positionMs) {
    std::lock_guard<std::mutex> lock(controlMutex_);
    if (!hasTrack_.load(std::memory_order_acquire)) {
        return false;
    }

    const bool wasPlaying = isPlaying_.load(std::memory_order_acquire);
    isPlaying_.store(false, std::memory_order_release);
    if (stream_) {
        stream_->requestPause();
        stream_->requestFlush();
    }

    const int64_t clampedMs = std::clamp<int64_t>(positionMs, 0, durationMs_.load(std::memory_order_acquire));
    ringBuffer_.reset();
    dspPipeline_.resetFilterStates();

    const bool ok = decoder_.seekToMs(clampedMs);
    decodeEof_.store(false, std::memory_order_release);
    trackEnded_.store(false, std::memory_order_release);
    seekBaseMs_.store(clampedMs, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);
    prefillRingBuffer();

    if (wasPlaying && stream_) {
        if (stream_->requestStart() == oboe::Result::OK) {
            isPlaying_.store(true, std::memory_order_release);
        }
    }
    decodeCv_.notify_all();
    return ok;
}

void OboeAudioEngine::stop() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    isPlaying_.store(false, std::memory_order_release);
    hasTrack_.store(false, std::memory_order_release);
    trackEnded_.store(false, std::memory_order_release);
    decodeEof_.store(false, std::memory_order_release);

    closeOboeStream();
    decoder_.close();
    ringBuffer_.reset();
    dspPipeline_.resetFilterStates();
    seekBaseMs_.store(0, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);
    durationMs_.store(0, std::memory_order_release);
    cachedStreamInfo_ = DecodedStreamInfo{};
}

void OboeAudioEngine::release() {
    stop();
    stopDecodeThread();
}

int64_t OboeAudioEngine::getPositionMs() const noexcept {
    const int32_t rate = std::max(1, outputSampleRateHz_.load(std::memory_order_acquire));
    const int64_t frames = playedFrames_.load(std::memory_order_acquire);
    const int64_t baseMs = seekBaseMs_.load(std::memory_order_acquire);
    const int64_t pos = baseMs + (frames * 1000LL) / rate;
    const int64_t dur = durationMs_.load(std::memory_order_acquire);
    return (dur > 0) ? std::clamp<int64_t>(pos, 0, dur) : std::max<int64_t>(0, pos);
}

int64_t OboeAudioEngine::getDurationMs() const noexcept {
    return durationMs_.load(std::memory_order_acquire);
}

bool OboeAudioEngine::isPlaying() const noexcept {
    return isPlaying_.load(std::memory_order_acquire);
}

bool OboeAudioEngine::isTrackEnded() const noexcept {
    return trackEnded_.load(std::memory_order_acquire);
}

DecodedStreamInfo OboeAudioEngine::getStreamInfo() const {
    return cachedStreamInfo_;
}

int32_t OboeAudioEngine::getOutputSampleRateHz() const noexcept {
    return outputSampleRateHz_.load(std::memory_order_acquire);
}

void OboeAudioEngine::updateDsp(
    bool eqEnabled,
    double preampDb,
    bool limiterEnabled,
    double balance,
    const double* bandGainsDb,
    std::size_t bandCount
) noexcept {
    dspPipeline_.setEqEnabled(eqEnabled);
    dspPipeline_.setPreampDb(preampDb);
    dspPipeline_.setLimiterEnabled(limiterEnabled);
    dspPipeline_.setBalance(balance);
    dspPipeline_.setBandGainsDb(bandGainsDb, bandCount);
}

void OboeAudioEngine::prefillRingBuffer() {
    std::vector<double> temp;
    // Prefill up to half the ring buffer (~0.65s) before starting audio playback.
    const std::size_t targetSamples = ringBuffer_.capacity() / 2;
    while (ringBuffer_.availableRead() < targetSamples && !decodeEof_.load(std::memory_order_acquire)) {
        const DecodeStatus status = decoder_.decodeNext(temp);
        if (status == DecodeStatus::EOF_REACHED || status == DecodeStatus::ERROR) {
            decodeEof_.store(true, std::memory_order_release);
            break;
        }
        if (!temp.empty()) {
            std::size_t offset = 0;
            while (offset < temp.size()) {
                const std::size_t pushed = ringBuffer_.push(temp.data() + offset, temp.size() - offset);
                if (pushed == 0) {
                    break;
                }
                offset += pushed;
            }
        }
    }
}

void OboeAudioEngine::decodeLoop() {
    std::vector<double> temp;
    temp.reserve(8192);

    while (!stopThreadRequested_.load(std::memory_order_acquire)) {
        bool didWork = false;
        {
            std::unique_lock<std::mutex> lock(controlMutex_, std::try_to_lock);
            if (lock.owns_lock() &&
                hasTrack_.load(std::memory_order_acquire) &&
                !decodeEof_.load(std::memory_order_acquire) &&
                ringBuffer_.availableWrite() >= 8192
            ) {
                const DecodeStatus status = decoder_.decodeNext(temp);
                if (status == DecodeStatus::EOF_REACHED || status == DecodeStatus::ERROR) {
                    decodeEof_.store(true, std::memory_order_release);
                } else if (!temp.empty()) {
                    std::size_t offset = 0;
                    while (offset < temp.size() && !stopThreadRequested_.load(std::memory_order_acquire)) {
                        const std::size_t pushed = ringBuffer_.push(temp.data() + offset, temp.size() - offset);
                        if (pushed == 0) {
                            break;
                        }
                        offset += pushed;
                    }
                    didWork = true;
                }
            }
        }

        if (!didWork) {
            std::unique_lock<std::mutex> wakeLock(decodeWakeMutex_);
            decodeCv_.wait_for(wakeLock, std::chrono::milliseconds(10), [this] {
                return stopThreadRequested_.load(std::memory_order_acquire) ||
                    (isPlaying_.load(std::memory_order_acquire) &&
                     !decodeEof_.load(std::memory_order_acquire) &&
                     ringBuffer_.availableWrite() >= 16384);
            });
        }
    }
}

oboe::DataCallbackResult OboeAudioEngine::onAudioReady(
    oboe::AudioStream* audioStream,
    void* audioData,
    int32_t numFrames
) {
    // STRICT REAL-TIME SAFETY: no allocations, no locks, no I/O, no JNI calls.
    if (audioStream == nullptr || audioData == nullptr || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    auto* out = static_cast<float*>(audioData);
    const std::size_t totalFrames = static_cast<std::size_t>(numFrames);

    if (!isPlaying_.load(std::memory_order_acquire) || !hasTrack_.load(std::memory_order_acquire)) {
        std::fill_n(out, totalFrames * 2, 0.0f);
        return oboe::DataCallbackResult::Continue;
    }

    std::array<double, kCallbackChunkFrames * 2> chunkIn{};
    std::size_t framesRemaining = totalFrames;
    std::size_t frameOffset = 0;

    while (framesRemaining > 0) {
        const std::size_t chunkFrames = std::min(framesRemaining, kCallbackChunkFrames);
        const std::size_t samplesWanted = chunkFrames * 2;
        const std::size_t poppedSamples = ringBuffer_.pop(chunkIn.data(), samplesWanted);
        const std::size_t poppedFrames = poppedSamples / 2;

        if (poppedFrames > 0) {
            dspPipeline_.processStereo(chunkIn.data(), out + frameOffset * 2, poppedFrames);
            playedFrames_.fetch_add(static_cast<int64_t>(poppedFrames), std::memory_order_relaxed);
            frameOffset += poppedFrames;
            framesRemaining -= poppedFrames;
        }

        if (poppedFrames < chunkFrames) {
            // Buffer underrun or EOF reached
            std::fill_n(out + frameOffset * 2, framesRemaining * 2, 0.0f);
            if (decodeEof_.load(std::memory_order_acquire) && ringBuffer_.availableRead() < 2) {
                isPlaying_.store(false, std::memory_order_release);
                trackEnded_.store(true, std::memory_order_release);
            }
            break;
        }
    }

    return oboe::DataCallbackResult::Continue;
}

void OboeAudioEngine::onErrorAfterClose(oboe::AudioStream* /* audioStream */, oboe::Result error) {
    if (error == oboe::Result::ErrorDisconnected) {
        isPlaying_.store(false, std::memory_order_release);
    }
}

} // namespace haudio
