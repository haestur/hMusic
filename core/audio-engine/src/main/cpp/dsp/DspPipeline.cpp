#include "dsp/DspPipeline.h"

#include <algorithm>
#include <cmath>
#include <numbers>

namespace haudio {

DspPipeline::DspPipeline() {
    for (auto& gain : bandGainsDb_) {
        gain.store(0.0, std::memory_order_relaxed);
    }
    syncParametersIfNeeded();
}

void DspPipeline::setSampleRate(double sampleRateHz) noexcept {
    if (sampleRateHz > 0.0) {
        targetSampleRateHz_.store(sampleRateHz, std::memory_order_relaxed);
        paramVersion_.fetch_add(1, std::memory_order_release);
    }
}

void DspPipeline::setEqEnabled(bool enabled) noexcept {
    eqEnabled_.store(enabled, std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setPeqEnabled(bool enabled) noexcept {
    peqEnabled_.store(enabled, std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setLimiterEnabled(bool enabled) noexcept {
    limiterEnabled_.store(enabled, std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setCrossfeedEnabled(bool enabled) noexcept {
    crossfeedEnabled_.store(enabled, std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setCrossfeedLevel(double level) noexcept {
    crossfeedLevel_.store(std::clamp(level, 0.0, 1.0), std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setPreampDb(double preampDb) noexcept {
    preampDb_.store(std::clamp(preampDb, kMinGainDb, kMaxGainDb), std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setReplayGainDb(double replayGainDb) noexcept {
    replayGainDb_.store(std::clamp(replayGainDb, -24.0, 24.0), std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setBalance(double balance) noexcept {
    balance_.store(std::clamp(balance, -1.0, 1.0), std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setBandGainsDb(const double* gainsDb, std::size_t count) noexcept {
    if (gainsDb == nullptr) {
        return;
    }
    const std::size_t limit = std::min(count, kEqBandCount);
    for (std::size_t i = 0; i < limit; ++i) {
        bandGainsDb_[i].store(std::clamp(gainsDb[i], kMinGainDb, kMaxGainDb), std::memory_order_relaxed);
    }
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setPeqBands(const PeqBandConfig* bands, std::size_t count) noexcept {
    const std::size_t activeCount = (bands == nullptr) ? 0 : std::min(count, kPeqBandCount);
    for (std::size_t i = 0; i < activeCount; ++i) {
        peqBands_[i].frequencyHz.store(std::clamp(bands[i].frequencyHz, 20.0, 20000.0), std::memory_order_relaxed);
        peqBands_[i].gainDb.store(std::clamp(bands[i].gainDb, kMinGainDb, kMaxGainDb), std::memory_order_relaxed);
        peqBands_[i].qFactor.store(std::clamp(bands[i].qFactor, 0.1, 18.0), std::memory_order_relaxed);
        peqBands_[i].filterType.store(static_cast<int32_t>(bands[i].filterType), std::memory_order_relaxed);
        peqBands_[i].enabled.store(bands[i].enabled, std::memory_order_relaxed);
    }
    for (std::size_t i = activeCount; i < kPeqBandCount; ++i) {
        peqBands_[i].enabled.store(false, std::memory_order_relaxed);
    }
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::resetFilterStates() noexcept {
    for (auto& st : leftStates_) {
        st = BiquadState{};
    }
    for (auto& st : rightStates_) {
        st = BiquadState{};
    }
    for (auto& st : peqLeftStates_) {
        st = BiquadState{};
    }
    for (auto& st : peqRightStates_) {
        st = BiquadState{};
    }
    crossfeedLpLeft_ = 0.0;
    crossfeedLpRight_ = 0.0;
}

void DspPipeline::syncParametersIfNeeded() noexcept {
    const uint64_t version = paramVersion_.load(std::memory_order_acquire);
    if (version == appliedVersion_) {
        return;
    }

    const double sampleRate = std::max(8000.0, targetSampleRateHz_.load(std::memory_order_relaxed));
    cachedEqEnabled_ = eqEnabled_.load(std::memory_order_relaxed);
    cachedPeqEnabled_ = peqEnabled_.load(std::memory_order_relaxed);
    cachedLimiterEnabled_ = limiterEnabled_.load(std::memory_order_relaxed);
    cachedCrossfeedEnabled_ = crossfeedEnabled_.load(std::memory_order_relaxed);

    const double level = crossfeedLevel_.load(std::memory_order_relaxed);
    // Bauer binaural crossfeed ~700 Hz single-pole low-pass on contralateral signal
    cachedCrossfeedCoeff_ = std::exp(-2.0 * std::numbers::pi * 700.0 / sampleRate);
    cachedCrossfeedMix_ = 0.30 * level;

    const double preampDb = preampDb_.load(std::memory_order_relaxed);
    const double rgDb = replayGainDb_.load(std::memory_order_relaxed);
    cachedPreampLinear_ = std::pow(10.0, (preampDb + rgDb) / 20.0);

    const double bal = balance_.load(std::memory_order_relaxed);
    cachedLeftGain_ = (bal <= 0.0) ? 1.0 : std::max(0.0, 1.0 - bal);
    cachedRightGain_ = (bal >= 0.0) ? 1.0 : std::max(0.0, 1.0 + bal);

    for (std::size_t i = 0; i < kEqBandCount; ++i) {
        const double gainDb = bandGainsDb_[i].load(std::memory_order_relaxed);
        coeffs_[i] = computeBiquad(kEqFrequenciesHz[i], sampleRate, gainDb, kGraphicEqQ, EqFilterType::Peaking);
    }

    for (std::size_t i = 0; i < kPeqBandCount; ++i) {
        const bool bandOn = peqBands_[i].enabled.load(std::memory_order_relaxed);
        if (!bandOn) {
            peqCoeffs_[i] = BiquadCoeffs{};
        } else {
            const double freq = peqBands_[i].frequencyHz.load(std::memory_order_relaxed);
            const double gain = peqBands_[i].gainDb.load(std::memory_order_relaxed);
            const double q = peqBands_[i].qFactor.load(std::memory_order_relaxed);
            const auto type = static_cast<EqFilterType>(peqBands_[i].filterType.load(std::memory_order_relaxed));
            peqCoeffs_[i] = computeBiquad(freq, sampleRate, gain, q, type);
        }
    }

    appliedVersion_ = version;
}

DspPipeline::BiquadCoeffs DspPipeline::computeBiquad(
    double centerFreqHz,
    double sampleRateHz,
    double gainDb,
    double q,
    EqFilterType type
) noexcept {
    if (sampleRateHz <= 0.0 || centerFreqHz <= 0.0 || centerFreqHz >= 0.49 * sampleRateHz) {
        return BiquadCoeffs{};
    }
    if ((type == EqFilterType::Peaking || type == EqFilterType::LowShelf || type == EqFilterType::HighShelf) &&
        std::abs(gainDb) < 1e-4) {
        return BiquadCoeffs{};
    }

    const double safeQ = std::clamp(q, 0.1, 18.0);
    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * std::numbers::pi * centerFreqHz / sampleRateHz;
    const double sinW0 = std::sin(w0);
    const double cosW0 = std::cos(w0);
    const double alpha = sinW0 / (2.0 * safeQ);

    double b0 = 1.0;
    double b1 = 0.0;
    double b2 = 0.0;
    double a0 = 1.0;
    double a1 = 0.0;
    double a2 = 0.0;

    switch (type) {
        case EqFilterType::Peaking: {
            a0 = 1.0 + alpha / a;
            b0 = 1.0 + alpha * a;
            b1 = -2.0 * cosW0;
            b2 = 1.0 - alpha * a;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha / a;
            break;
        }
        case EqFilterType::LowShelf: {
            const double twoSqrtAAlpha = 2.0 * std::sqrt(a) * alpha;
            a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha;
            b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha);
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0);
            b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha);
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0);
            a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha;
            break;
        }
        case EqFilterType::HighShelf: {
            const double twoSqrtAAlpha = 2.0 * std::sqrt(a) * alpha;
            a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha;
            b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha);
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0);
            b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha);
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0);
            a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha;
            break;
        }
        case EqFilterType::LowPass: {
            a0 = 1.0 + alpha;
            b0 = (1.0 - cosW0) * 0.5;
            b1 = 1.0 - cosW0;
            b2 = (1.0 - cosW0) * 0.5;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case EqFilterType::HighPass: {
            a0 = 1.0 + alpha;
            b0 = (1.0 + cosW0) * 0.5;
            b1 = -(1.0 + cosW0);
            b2 = (1.0 + cosW0) * 0.5;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
    }

    if (std::abs(a0) < 1e-12) {
        return BiquadCoeffs{};
    }

    return BiquadCoeffs{
        .b0 = b0 / a0,
        .b1 = b1 / a0,
        .b2 = b2 / a0,
        .a1 = a1 / a0,
        .a2 = a2 / a0,
    };
}

void DspPipeline::processStereoDouble(
    const double* interleavedIn,
    double* interleavedOut,
    std::size_t frameCount
) noexcept {
    if (interleavedIn == nullptr || interleavedOut == nullptr || frameCount == 0) {
        return;
    }

    syncParametersIfNeeded();

    const bool applyEq = cachedEqEnabled_;
    const bool applyPeq = cachedPeqEnabled_;
    const bool applyLimiter = cachedLimiterEnabled_;
    const bool applyCrossfeed = cachedCrossfeedEnabled_;
    const double lpCoeff = cachedCrossfeedCoeff_;
    const double crossMix = cachedCrossfeedMix_;
    const double preamp = cachedPreampLinear_;
    const double leftGain = cachedLeftGain_;
    const double rightGain = cachedRightGain_;

    auto runBiquadBank = [](auto& coeffsBank, auto& leftBank, auto& rightBank, std::size_t count, double& l, double& r) {
        for (std::size_t band = 0; band < count; ++band) {
            const BiquadCoeffs& c = coeffsBank[band];
            if (c.b0 == 1.0 && c.b1 == 0.0 && c.b2 == 0.0 && c.a1 == 0.0 && c.a2 == 0.0) {
                continue;
            }

            BiquadState& ls = leftBank[band];
            const double yl = c.b0 * l + ls.z1;
            ls.z1 = c.b1 * l - c.a1 * yl + ls.z2;
            ls.z2 = c.b2 * l - c.a2 * yl;
            l = yl;

            BiquadState& rs = rightBank[band];
            const double yr = c.b0 * r + rs.z1;
            rs.z1 = c.b1 * r - c.a1 * yr + rs.z2;
            rs.z2 = c.b2 * r - c.a2 * yr;
            r = yr;
        }
    };

    for (std::size_t frame = 0; frame < frameCount; ++frame) {
        double left = interleavedIn[frame * 2] * preamp;
        double right = interleavedIn[frame * 2 + 1] * preamp;

        if (applyEq) {
            runBiquadBank(coeffs_, leftStates_, rightStates_, kEqBandCount, left, right);
        }

        if (applyPeq) {
            runBiquadBank(peqCoeffs_, peqLeftStates_, peqRightStates_, kPeqBandCount, left, right);
        }

        if (applyCrossfeed) {
            crossfeedLpLeft_ = (1.0 - lpCoeff) * left + lpCoeff * crossfeedLpLeft_;
            crossfeedLpRight_ = (1.0 - lpCoeff) * right + lpCoeff * crossfeedLpRight_;
            const double directScale = 1.0 - 0.5 * crossMix;
            const double nextLeft = directScale * left + crossMix * crossfeedLpRight_;
            const double nextRight = directScale * right + crossMix * crossfeedLpLeft_;
            left = nextLeft;
            right = nextRight;
        }

        left *= leftGain;
        right *= rightGain;

        if (applyLimiter) {
            left = softLimit(left);
            right = softLimit(right);
        } else {
            left = std::clamp(left, -1.0, 1.0);
            right = std::clamp(right, -1.0, 1.0);
        }

        interleavedOut[frame * 2] = left;
        interleavedOut[frame * 2 + 1] = right;
    }
}

void DspPipeline::processStereo(
    const double* interleavedIn,
    float* interleavedOut,
    std::size_t frameCount
) noexcept {
    if (interleavedIn == nullptr || interleavedOut == nullptr || frameCount == 0) {
        return;
    }

    // Reuse processStereoDouble in fixed chunks so zero heap allocation occurs on RT thread
    constexpr std::size_t kChunkFrames = 512;
    std::array<double, kChunkFrames * 2> scratch{};
    std::size_t offset = 0;
    while (offset < frameCount) {
        const std::size_t batch = std::min(kChunkFrames, frameCount - offset);
        processStereoDouble(interleavedIn + offset * 2, scratch.data(), batch);
        for (std::size_t i = 0; i < batch * 2; ++i) {
            interleavedOut[offset * 2 + i] = static_cast<float>(scratch[i]);
        }
        offset += batch;
    }
}

double DspPipeline::softLimit(double sample) noexcept {
    const double absVal = std::abs(sample);
    if (absVal <= kLimiterThresholdLinear) {
        return sample;
    }
    constexpr double headroom = 1.0 - kLimiterThresholdLinear;
    const double compressed = std::min(
        1.0,
        kLimiterThresholdLinear + headroom * std::tanh((absVal - kLimiterThresholdLinear) / headroom)
    );
    return (sample < 0.0) ? -compressed : compressed;
}

int16_t DspPipeline::quantizeInt16WithTpdf(double sample, uint64_t& rngState) noexcept {
    if (sample >= 1.0) {
        return 32767;
    }
    if (sample <= -1.0) {
        return -32768;
    }

    auto nextUniform = [&rngState]() noexcept -> double {
        if (rngState == 0) {
            rngState = 0x9E3779B97F4A7C15ULL;
        }
        rngState ^= rngState >> 12;
        rngState ^= rngState << 25;
        rngState ^= rngState >> 27;
        const uint64_t val = rngState * 0x2545F4914F6CDD1DULL;
        return static_cast<double>(val >> 11) * (1.0 / 9007199254740992.0);
    };

    const double tpdf = (nextUniform() - nextUniform());
    const double scaled = sample * 32767.0 + tpdf;
    const long rounded = std::lround(scaled);
    return static_cast<int16_t>(std::clamp<long>(rounded, -32768L, 32767L));
}

int32_t DspPipeline::quantizeInt24WithTpdf(double sample, uint64_t& rngState) noexcept {
    if (sample >= 1.0) {
        return 8388607;
    }
    if (sample <= -1.0) {
        return -8388608;
    }

    auto nextUniform = [&rngState]() noexcept -> double {
        if (rngState == 0) {
            rngState = 0x9E3779B97F4A7C15ULL;
        }
        rngState ^= rngState >> 12;
        rngState ^= rngState << 25;
        rngState ^= rngState >> 27;
        const uint64_t val = rngState * 0x2545F4914F6CDD1DULL;
        return static_cast<double>(val >> 11) * (1.0 / 9007199254740992.0);
    };

    const double tpdf = (nextUniform() - nextUniform());
    const double scaled = sample * 8388607.0 + tpdf;
    const long long rounded = std::llround(scaled);
    return static_cast<int32_t>(std::clamp<long long>(rounded, -8388608LL, 8388607LL));
}

} // namespace haudio
