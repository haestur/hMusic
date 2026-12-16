#include "engine/OboeAudioEngine.h"

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <sstream>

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
    return openFdWithRange(fd, 0, 0);
}

bool OboeAudioEngine::openFdWithRange(int fd, int64_t cueStartMs, int64_t cueEndMs) {
    std::lock_guard<std::mutex> lock(controlMutex_);

    isPlaying_.store(false, std::memory_order_release);
    hasTrack_.store(false, std::memory_order_release);
    trackEnded_.store(false, std::memory_order_release);
    decodeEof_.store(false, std::memory_order_release);
    gaplessTransitionPending_.store(false, std::memory_order_release);
    hasNextTrack_.store(false, std::memory_order_release);
    nextDecoder_.close();

    closeOboeStream();
    usbOutput_.pause();
    decoder_.close();
    ringBuffer_.reset();
    dspPipeline_.resetFilterStates();
    resampleCursor_ = 0.0;
    decodedFramesTotal_ = 0;

    if (!decoder_.openFd(fd)) {
        return false;
    }

    cachedStreamInfo_ = decoder_.streamInfo();
    activeCueStartMs_ = std::max<int64_t>(0, cueStartMs);
    activeCueEndMs_ = std::max<int64_t>(0, cueEndMs);

    int64_t effectiveDurationMs = cachedStreamInfo_.durationMs;
    if (activeCueEndMs_ > activeCueStartMs_) {
        effectiveDurationMs = activeCueEndMs_ - activeCueStartMs_;
    } else if (activeCueStartMs_ > 0 && cachedStreamInfo_.durationMs > activeCueStartMs_) {
        effectiveDurationMs = cachedStreamInfo_.durationMs - activeCueStartMs_;
    }

    durationMs_.store(std::max<int64_t>(0, effectiveDurationMs), std::memory_order_release);
    seekBaseMs_.store(0, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);

    if (activeCueStartMs_ > 0) {
        decoder_.seekToMs(activeCueStartMs_);
    }

    const auto mode = static_cast<EngineOutputMode>(outputMode_.load(std::memory_order_acquire));
    int32_t actualRate = cachedStreamInfo_.sampleRateHz;

    if (mode == EngineOutputMode::DirectUsbDac && usbOutput_.isOpen() && !usbOutput_.isDisconnected()) {
        actualRate = usbOutput_.sampleRateHz();
    } else {
        if (!openOboeStream(cachedStreamInfo_.sampleRateHz)) {
            decoder_.close();
            return false;
        }
        actualRate = stream_ ? stream_->getSampleRate() : cachedStreamInfo_.sampleRateHz;
    }

    outputSampleRateHz_.store(actualRate, std::memory_order_release);
    decoder_.configureOutputSampleRate(actualRate);
    dspPipeline_.setSampleRate(static_cast<double>(actualRate));

    hasTrack_.store(true, std::memory_order_release);
    prefillRingBuffer();
    return true;
}

bool OboeAudioEngine::queueNextFd(int fd, int64_t cueStartMs, int64_t cueEndMs) {
    std::lock_guard<std::mutex> lock(controlMutex_);
    hasNextTrack_.store(false, std::memory_order_release);
    nextDecoder_.close();

    if (fd < 0 || !nextDecoder_.openFd(fd)) {
        return false;
    }

    nextStreamInfo_ = nextDecoder_.streamInfo();
    nextCueStartMs_ = std::max<int64_t>(0, cueStartMs);
    nextCueEndMs_ = std::max<int64_t>(0, cueEndMs);
    if (nextCueStartMs_ > 0) {
        nextDecoder_.seekToMs(nextCueStartMs_);
    }

    const int32_t outRate = outputSampleRateHz_.load(std::memory_order_acquire);
    nextDecoder_.configureOutputSampleRate(outRate);
    hasNextTrack_.store(true, std::memory_order_release);
    decodeCv_.notify_all();
    return true;
}

void OboeAudioEngine::clearNextFd() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    hasNextTrack_.store(false, std::memory_order_release);
    nextDecoder_.close();
}

bool OboeAudioEngine::openOboeStream(int32_t requestedSampleRateHz) {
    const auto mode = static_cast<EngineOutputMode>(outputMode_.load(std::memory_order_acquire));
    const int32_t devId = targetDeviceId_.load(std::memory_order_acquire);
    const bool wantExclusive = (mode == EngineOutputMode::BitPerfect) || exclusiveMode_.load(std::memory_order_acquire);

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setAudioApi(oboe::AudioApi::Unspecified)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(wantExclusive ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setSampleRate(requestedSampleRateHz)
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Best)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    if (devId > 0) {
        builder.setDeviceId(devId);
    }

    oboe::Result result = builder.openStream(stream_);
    if (result != oboe::Result::OK || !stream_) {
        stream_.reset();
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
        if (devId > 0) {
            fallbackBuilder.setDeviceId(devId);
        }
        result = fallbackBuilder.openStream(stream_);
        if (result != oboe::Result::OK || !stream_) {
            stream_.reset();
            oboeBitPerfectActive_.store(false, std::memory_order_release);
            return false;
        }
    }

    const bool gotExclusive = stream_->getSharingMode() == oboe::SharingMode::Exclusive;
    const bool matchedRate = stream_->getSampleRate() == requestedSampleRateHz;
    oboeBitPerfectActive_.store(wantExclusive && gotExclusive && matchedRate, std::memory_order_release);
    return true;
}

void OboeAudioEngine::closeOboeStream() {
    if (stream_) {
        stream_->requestStop();
        stream_->close();
        stream_.reset();
    }
    oboeBitPerfectActive_.store(false, std::memory_order_release);
}

void OboeAudioEngine::setOutputConfig(int32_t mode, int32_t androidDeviceId, bool exclusive) {
    outputMode_.store(mode, std::memory_order_release);
    targetDeviceId_.store(androidDeviceId, std::memory_order_release);
    exclusiveMode_.store(exclusive, std::memory_order_release);
}

bool OboeAudioEngine::openUsbDac(const UsbDacEndpointConfig& config) {
    std::lock_guard<std::mutex> lock(controlMutex_);
    return usbOutput_.open(config);
}

void OboeAudioEngine::disconnectUsbDac() {
    isPlaying_.store(false, std::memory_order_release);
    usbOutput_.close();
}

bool OboeAudioEngine::setUsbHardwareVolume(double normalizedVolume) {
    return usbOutput_.setHardwareVolume(normalizedVolume);
}

void OboeAudioEngine::setGaplessEnabled(bool enabled) noexcept {
    gaplessEnabled_.store(enabled, std::memory_order_release);
}

void OboeAudioEngine::setCrossfadeMs(int32_t crossfadeMs) noexcept {
    crossfadeMs_.store(std::clamp(crossfadeMs, 0, 12000), std::memory_order_release);
}

void OboeAudioEngine::setSpeedPitch(double speed, double pitchSemitones) noexcept {
    speed_.store(std::clamp(speed, 0.5, 2.0), std::memory_order_release);
    pitchSemitones_.store(std::clamp(pitchSemitones, -12.0, 12.0), std::memory_order_release);
}

bool OboeAudioEngine::play() {
    std::lock_guard<std::mutex> lock(controlMutex_);
    if (!hasTrack_.load(std::memory_order_acquire)) {
        return false;
    }

    if (trackEnded_.load(std::memory_order_acquire)) {
        if (stream_) {
            stream_->requestPause();
            stream_->requestFlush();
        }
        ringBuffer_.reset();
        decoder_.seekToMs(activeCueStartMs_);
        decodedFramesTotal_ = 0;
        decodeEof_.store(false, std::memory_order_release);
        trackEnded_.store(false, std::memory_order_release);
        seekBaseMs_.store(0, std::memory_order_release);
        playedFrames_.store(0, std::memory_order_release);
        prefillRingBuffer();
    }

    if (isUsingUsbDac()) {
        if (!usbOutput_.start()) {
            return false;
        }
        isPlaying_.store(true, std::memory_order_release);
        decodeCv_.notify_all();
        return true;
    }

    if (!stream_) {
        return false;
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
    usbOutput_.pause();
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
    usbOutput_.pause();
    if (stream_) {
        stream_->requestPause();
        stream_->requestFlush();
    }

    const int64_t dur = durationMs_.load(std::memory_order_acquire);
    const int64_t clampedRelMs = (dur > 0) ? std::clamp<int64_t>(positionMs, 0, dur) : std::max<int64_t>(0, positionMs);
    ringBuffer_.reset();
    dspPipeline_.resetFilterStates();
    resampleCursor_ = 0.0;

    const bool ok = decoder_.seekToMs(activeCueStartMs_ + clampedRelMs);
    decodedFramesTotal_ = (clampedRelMs * outputSampleRateHz_.load(std::memory_order_acquire)) / 1000LL;
    decodeEof_.store(false, std::memory_order_release);
    trackEnded_.store(false, std::memory_order_release);
    seekBaseMs_.store(clampedRelMs, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);
    prefillRingBuffer();

    if (wasPlaying) {
        if (isUsingUsbDac()) {
            if (usbOutput_.start()) {
                isPlaying_.store(true, std::memory_order_release);
            }
        } else if (stream_ && stream_->requestStart() == oboe::Result::OK) {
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
    hasNextTrack_.store(false, std::memory_order_release);
    trackEnded_.store(false, std::memory_order_release);
    decodeEof_.store(false, std::memory_order_release);
    gaplessTransitionPending_.store(false, std::memory_order_release);

    usbOutput_.pause();
    closeOboeStream();
    decoder_.close();
    nextDecoder_.close();
    ringBuffer_.reset();
    dspPipeline_.resetFilterStates();
    seekBaseMs_.store(0, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);
    durationMs_.store(0, std::memory_order_release);
    cachedStreamInfo_ = DecodedStreamInfo{};
}

void OboeAudioEngine::release() {
    stop();
    usbOutput_.close();
    stopDecodeThread();
}

int64_t OboeAudioEngine::getPositionMs() const noexcept {
    const int32_t rate = std::max(1, outputSampleRateHz_.load(std::memory_order_acquire));
    const int64_t frames = playedFrames_.load(std::memory_order_acquire);
    const int64_t baseMs = seekBaseMs_.load(std::memory_order_acquire);
    const double speed = speed_.load(std::memory_order_acquire);
    const int64_t scaledMs = static_cast<int64_t>((static_cast<double>(frames) * 1000.0 * speed) / rate);
    const int64_t pos = baseMs + scaledMs;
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

bool OboeAudioEngine::consumeGaplessTransition() noexcept {
    return gaplessTransitionPending_.exchange(false, std::memory_order_acq_rel);
}

bool OboeAudioEngine::isUsbDisconnected() const noexcept {
    return usbOutput_.isDisconnected();
}

DecodedStreamInfo OboeAudioEngine::getStreamInfo() const {
    return cachedStreamInfo_;
}

int32_t OboeAudioEngine::getOutputSampleRateHz() const noexcept {
    return outputSampleRateHz_.load(std::memory_order_acquire);
}

bool OboeAudioEngine::isUsingBitPerfectOutput() const noexcept {
    return oboeBitPerfectActive_.load(std::memory_order_acquire) || isUsingUsbDac();
}

bool OboeAudioEngine::isUsingUsbDac() const noexcept {
    return static_cast<EngineOutputMode>(outputMode_.load(std::memory_order_acquire)) == EngineOutputMode::DirectUsbDac &&
        usbOutput_.isOpen() &&
        !usbOutput_.isDisconnected();
}

std::string OboeAudioEngine::getSignalPathDescription() const {
    std::ostringstream oss;
    const auto info = cachedStreamInfo_;
    const int32_t outRate = outputSampleRateHz_.load(std::memory_order_acquire);
    if (info.sampleRateHz <= 0) {
        return "Oboe (" + std::string(oboe::getVersionText()) + ")";
    }

    oss << info.codecName << " " << info.bitDepth << "-bit/" << info.sampleRateHz << "Hz -> ";
    if (isUsingUsbDac()) {
        oss << "Direct USB DAC " << usbOutput_.bitDepth() << "-bit/" << usbOutput_.sampleRateHz() << "Hz";
    } else if (oboeBitPerfectActive_.load(std::memory_order_acquire)) {
        oss << "Bit-Perfect Exclusive " << outRate << "Hz";
    } else {
        oss << "Oboe Audio " << outRate << "Hz";
    }
    return oss.str();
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

void OboeAudioEngine::updateDspExtended(
    bool peqEnabled,
    const PeqBandConfig* peqBands,
    std::size_t peqCount,
    bool crossfeedEnabled,
    double crossfeedLevel,
    double replayGainDb
) noexcept {
    dspPipeline_.setPeqEnabled(peqEnabled);
    dspPipeline_.setPeqBands(peqBands, peqCount);
    dspPipeline_.setCrossfeedEnabled(crossfeedEnabled);
    dspPipeline_.setCrossfeedLevel(crossfeedLevel);
    dspPipeline_.setReplayGainDb(replayGainDb);
}

void OboeAudioEngine::processAndPushDecodedFrames(
    const std::vector<double>& decodedStereo,
    std::vector<double>& scratchResampled
) {
    if (decodedStereo.empty()) {
        return;
    }

    const double currentSpeed = speed_.load(std::memory_order_acquire);
    const double pitchSemitones = pitchSemitones_.load(std::memory_order_acquire);
    const double pitchRatio = std::pow(2.0, pitchSemitones / 12.0);
    const double totalRateStep = currentSpeed * pitchRatio;

    const std::vector<double>* toPush = &decodedStereo;

    if (std::abs(totalRateStep - 1.0) > 0.005) {
        const std::size_t inFrames = decodedStereo.size() / 2;
        scratchResampled.clear();
        while (resampleCursor_ < static_cast<double>(inFrames - 1)) {
            const auto i0 = static_cast<std::size_t>(resampleCursor_);
            const std::size_t i1 = std::min(i0 + 1, inFrames - 1);
            const double frac = resampleCursor_ - static_cast<double>(i0);
            const double l = decodedStereo[i0 * 2] * (1.0 - frac) + decodedStereo[i1 * 2] * frac;
            const double r = decodedStereo[i0 * 2 + 1] * (1.0 - frac) + decodedStereo[i1 * 2 + 1] * frac;
            scratchResampled.push_back(l);
            scratchResampled.push_back(r);
            resampleCursor_ += totalRateStep;
        }
        resampleCursor_ -= static_cast<double>(inFrames);
        if (resampleCursor_ < 0.0) {
            resampleCursor_ = 0.0;
        }
        toPush = &scratchResampled;
    }

    // Apply soft fade-in ramp when transitioning with crossfade
    if (crossfadeRemainingFrames_ > 0 && crossfadeTotalFrames_ > 0 && !toPush->empty()) {
        scratchResampled = *toPush;
        const std::size_t frames = scratchResampled.size() / 2;
        for (std::size_t f = 0; f < frames && crossfadeRemainingFrames_ > 0; ++f) {
            const double progress = 1.0 - (static_cast<double>(crossfadeRemainingFrames_) / static_cast<double>(crossfadeTotalFrames_));
            scratchResampled[f * 2] *= progress;
            scratchResampled[f * 2 + 1] *= progress;
            --crossfadeRemainingFrames_;
        }
        toPush = &scratchResampled;
    }

    std::size_t offset = 0;
    while (offset < toPush->size() && !stopThreadRequested_.load(std::memory_order_acquire)) {
        const std::size_t pushed = ringBuffer_.push(toPush->data() + offset, toPush->size() - offset);
        if (pushed == 0) {
            break;
        }
        offset += pushed;
    }
}

void OboeAudioEngine::pullNextDecoderForGaplessOrCrossfade(std::vector<double>& currentStereo) {
    if (!hasNextTrack_.load(std::memory_order_acquire)) {
        decodeEof_.store(true, std::memory_order_release);
        return;
    }

    const int32_t outRate = std::max(1, outputSampleRateHz_.load(std::memory_order_acquire));
    const int32_t xfadeMs = crossfadeMs_.load(std::memory_order_acquire);

    // Optional fade-out tail on remaining buffer or fade-in on new track
    crossfadeTotalFrames_ = (xfadeMs > 0) ? ((static_cast<int64_t>(xfadeMs) * outRate) / 1000LL) : 0;
    crossfadeRemainingFrames_ = crossfadeTotalFrames_;

    decoder_ = std::move(nextDecoder_);
    cachedStreamInfo_ = nextStreamInfo_;
    activeCueStartMs_ = nextCueStartMs_;
    activeCueEndMs_ = nextCueEndMs_;

    int64_t effectiveDur = cachedStreamInfo_.durationMs;
    if (activeCueEndMs_ > activeCueStartMs_) {
        effectiveDur = activeCueEndMs_ - activeCueStartMs_;
    } else if (activeCueStartMs_ > 0 && cachedStreamInfo_.durationMs > activeCueStartMs_) {
        effectiveDur = cachedStreamInfo_.durationMs - activeCueStartMs_;
    }

    durationMs_.store(std::max<int64_t>(0, effectiveDur), std::memory_order_release);
    seekBaseMs_.store(0, std::memory_order_release);
    playedFrames_.store(0, std::memory_order_release);
    decodedFramesTotal_ = 0;
    hasNextTrack_.store(false, std::memory_order_release);
    gaplessTransitionPending_.store(true, std::memory_order_release);
    decodeEof_.store(false, std::memory_order_release);
    currentStereo.clear();
}

void OboeAudioEngine::prefillRingBuffer() {
    std::vector<double> temp;
    std::vector<double> scratch;
    const std::size_t targetSamples = ringBuffer_.capacity() / 2;
    while (ringBuffer_.availableRead() < targetSamples && !decodeEof_.load(std::memory_order_acquire)) {
        const DecodeStatus status = decoder_.decodeNext(temp);
        if (status == DecodeStatus::EOF_REACHED || status == DecodeStatus::ERROR) {
            decodeEof_.store(true, std::memory_order_release);
            break;
        }
        processAndPushDecodedFrames(temp, scratch);
        decodedFramesTotal_ += static_cast<int64_t>(temp.size() / 2);
    }
}

void OboeAudioEngine::decodeLoop() {
    std::vector<double> temp;
    std::vector<double> scratch;
    temp.reserve(8192);
    scratch.reserve(8192);

    while (!stopThreadRequested_.load(std::memory_order_acquire)) {
        if (usbOutput_.isOpen() && usbOutput_.isDisconnected()) {
            isPlaying_.store(false, std::memory_order_release);
        }

        const int64_t usbFrames = usbOutput_.consumeFramesPlayed();
        if (usbFrames > 0) {
            playedFrames_.fetch_add(usbFrames, std::memory_order_relaxed);
            if (decodeEof_.load(std::memory_order_acquire) && ringBuffer_.availableRead() < 2) {
                isPlaying_.store(false, std::memory_order_release);
                usbOutput_.pause();
                trackEnded_.store(true, std::memory_order_release);
            }
        }

        bool didWork = false;
        {
            std::unique_lock<std::mutex> lock(controlMutex_, std::try_to_lock);
            if (lock.owns_lock() &&
                hasTrack_.load(std::memory_order_acquire) &&
                !decodeEof_.load(std::memory_order_acquire) &&
                ringBuffer_.availableWrite() >= 8192
            ) {
                const int32_t rate = std::max(1, outputSampleRateHz_.load(std::memory_order_acquire));
                const bool reachedCueEnd = activeCueEndMs_ > activeCueStartMs_ &&
                    ((decodedFramesTotal_ * 1000LL) / rate) >= (activeCueEndMs_ - activeCueStartMs_);

                if (reachedCueEnd) {
                    if (gaplessEnabled_.load(std::memory_order_acquire) && hasNextTrack_.load(std::memory_order_acquire)) {
                        pullNextDecoderForGaplessOrCrossfade(temp);
                        didWork = true;
                    } else {
                        decodeEof_.store(true, std::memory_order_release);
                    }
                } else {
                    const DecodeStatus status = decoder_.decodeNext(temp);
                    if (status == DecodeStatus::EOF_REACHED || status == DecodeStatus::ERROR) {
                        if (gaplessEnabled_.load(std::memory_order_acquire) && hasNextTrack_.load(std::memory_order_acquire)) {
                            pullNextDecoderForGaplessOrCrossfade(temp);
                            didWork = true;
                        } else {
                            decodeEof_.store(true, std::memory_order_release);
                        }
                    } else if (!temp.empty()) {
                        processAndPushDecodedFrames(temp, scratch);
                        decodedFramesTotal_ += static_cast<int64_t>(temp.size() / 2);
                        didWork = true;
                    }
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

    if (!isPlaying_.load(std::memory_order_acquire) ||
        !hasTrack_.load(std::memory_order_acquire) ||
        isUsingUsbDac()
    ) {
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
        oboeBitPerfectActive_.store(false, std::memory_order_release);
    }
}

} // namespace haudio
