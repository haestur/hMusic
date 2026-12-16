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

void DspPipeline::setLimiterEnabled(bool enabled) noexcept {
    limiterEnabled_.store(enabled, std::memory_order_relaxed);
    paramVersion_.fetch_add(1, std::memory_order_release);
}

void DspPipeline::setPreampDb(double preampDb) noexcept {
    preampDb_.store(std::clamp(preampDb, kMinGainDb, kMaxGainDb), std::memory_order_relaxed);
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

void DspPipeline::resetFilterStates() noexcept {
    for (auto& st : leftStates_) {
        st = BiquadState{};
    }
    for (auto& st : rightStates_) {
        st = BiquadState{};
    }
}

void DspPipeline::syncParametersIfNeeded() noexcept {
    const uint64_t version = paramVersion_.load(std::memory_order_acquire);
    if (version == appliedVersion_) {
        return;
    }

    const double sampleRate = targetSampleRateHz_.load(std::memory_order_relaxed);
    cachedEqEnabled_ = eqEnabled_.load(std::memory_order_relaxed);
    cachedLimiterEnabled_ = limiterEnabled_.load(std::memory_order_relaxed);
    const double preampDb = preampDb_.load(std::memory_order_relaxed);
    cachedPreampLinear_ = std::pow(10.0, preampDb / 20.0);

    const double bal = balance_.load(std::memory_order_relaxed);
    cachedLeftGain_ = (bal <= 0.0) ? 1.0 : std::max(0.0, 1.0 - bal);
    cachedRightGain_ = (bal >= 0.0) ? 1.0 : std::max(0.0, 1.0 + bal);

    for (std::size_t i = 0; i < kEqBandCount; ++i) {
        const double gainDb = bandGainsDb_[i].load(std::memory_order_relaxed);
        coeffs_[i] = computePeakingBiquad(kEqFrequenciesHz[i], sampleRate, gainDb, kGraphicEqQ);
    }

    appliedVersion_ = version;
}

DspPipeline::BiquadCoeffs DspPipeline::computePeakingBiquad(
    double centerFreqHz,
    double sampleRateHz,
    double gainDb,
    double q
) noexcept {
    if (sampleRateHz <= 0.0 || centerFreqHz <= 0.0 || centerFreqHz >= 0.49 * sampleRateHz || std::abs(gainDb) < 1e-4) {
        return BiquadCoeffs{};
    }

    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * std::numbers::pi * centerFreqHz / sampleRateHz;
    const double sinW0 = std::sin(w0);
    const double cosW0 = std::cos(w0);
    const double alpha = sinW0 / (2.0 * q);

    const double a0 = 1.0 + alpha / a;
    if (std::abs(a0) < 1e-12) {
        return BiquadCoeffs{};
    }

    BiquadCoeffs c;
    c.b0 = (1.0 + alpha * a) / a0;
    c.b1 = (-2.0 * cosW0) / a0;
    c.b2 = (1.0 - alpha * a) / a0;
    c.a1 = (-2.0 * cosW0) / a0;
    c.a2 = (1.0 - alpha / a) / a0;
    return c;
}

void DspPipeline::processStereo(
    const double* interleavedIn,
    float* interleavedOut,
    std::size_t frameCount
) noexcept {
    if (interleavedIn == nullptr || interleavedOut == nullptr || frameCount == 0) {
        return;
    }

    syncParametersIfNeeded();

    const bool applyEq = cachedEqEnabled_;
    const bool applyLimiter = cachedLimiterEnabled_;
    const double preamp = cachedPreampLinear_;
    const double leftGain = cachedLeftGain_;
    const double rightGain = cachedRightGain_;

    for (std::size_t frame = 0; frame < frameCount; ++frame) {
        double left = interleavedIn[frame * 2] * preamp;
        double right = interleavedIn[frame * 2 + 1] * preamp;

        if (applyEq) {
            for (std::size_t band = 0; band < kEqBandCount; ++band) {
                const BiquadCoeffs& c = coeffs_[band];
                if (c.b0 == 1.0 && c.b1 == 0.0 && c.b2 == 0.0 && c.a1 == 0.0 && c.a2 == 0.0) {
                    continue;
                }

                BiquadState& ls = leftStates_[band];
                const double yl = c.b0 * left + ls.z1;
                ls.z1 = c.b1 * left - c.a1 * yl + ls.z2;
                ls.z2 = c.b2 * left - c.a2 * yl;
                left = yl;

                BiquadState& rs = rightStates_[band];
                const double yr = c.b0 * right + rs.z1;
                rs.z1 = c.b1 * right - c.a1 * yr + rs.z2;
                rs.z2 = c.b2 * right - c.a2 * yr;
                right = yr;
            }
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

        interleavedOut[frame * 2] = static_cast<float>(left);
        interleavedOut[frame * 2 + 1] = static_cast<float>(right);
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
        // xorshift64*
        if (rngState == 0) {
            rngState = 0x9E3779B97F4A7C15ULL;
        }
        rngState ^= rngState >> 12;
        rngState ^= rngState << 25;
        rngState ^= rngState >> 27;
        const uint64_t val = rngState * 0x2545F4914F6CDD1DULL;
        // Map top 53 bits to [0.0, 1.0)
        return static_cast<double>(val >> 11) * (1.0 / 9007199254740992.0);
    };

    // TPDF dither in [-1.0, +1.0] LSB
    const double tpdf = (nextUniform() - nextUniform());
    const double scaled = sample * 32767.0 + tpdf;
    const long rounded = std::lround(scaled);
    return static_cast<int16_t>(std::clamp<long>(rounded, -32768L, 32767L));
}

} // namespace haudio
