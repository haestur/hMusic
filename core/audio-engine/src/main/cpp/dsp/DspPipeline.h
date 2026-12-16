#pragma once

#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>

namespace haudio {

class DspPipeline final {
public:
    static constexpr std::size_t kEqBandCount = 20;
    static constexpr double kMinGainDb = -15.0;
    static constexpr double kMaxGainDb = 15.0;
    static constexpr double kGraphicEqQ = 2.15;
    static constexpr double kLimiterThresholdLinear = 0.9885530946569389; // 10^(-0.1 / 20)

    static constexpr std::array<double, kEqBandCount> kEqFrequenciesHz = {
        31.0,   45.0,   62.0,   90.0,   125.0,
        180.0,  250.0,  355.0,  500.0,  710.0,
        1000.0, 1400.0, 2000.0, 2800.0, 4000.0,
        5600.0, 8000.0, 11200.0, 14000.0, 16000.0,
    };

    DspPipeline();

    void setSampleRate(double sampleRateHz) noexcept;
    void setEqEnabled(bool enabled) noexcept;
    void setLimiterEnabled(bool enabled) noexcept;
    void setPreampDb(double preampDb) noexcept;
    void setBalance(double balance) noexcept;
    void setBandGainsDb(const double* gainsDb, std::size_t count) noexcept;
    void resetFilterStates() noexcept;

    // Audio-thread safe: zero heap allocations, zero locks.
    void processStereo(const double* interleavedIn, float* interleavedOut, std::size_t frameCount) noexcept;

    // Pure math helpers (also covered by C++ host tests).
    static double softLimit(double sample) noexcept;
    static int16_t quantizeInt16WithTpdf(double sample, uint64_t& rngState) noexcept;

private:
    struct BiquadCoeffs {
        double b0 = 1.0;
        double b1 = 0.0;
        double b2 = 0.0;
        double a1 = 0.0;
        double a2 = 0.0;
    };

    struct BiquadState {
        double z1 = 0.0;
        double z2 = 0.0;
    };

    void syncParametersIfNeeded() noexcept;
    static BiquadCoeffs computePeakingBiquad(double centerFreqHz, double sampleRateHz, double gainDb, double q) noexcept;

    // Atomic parameters written from UI/control thread
    std::atomic<double> targetSampleRateHz_{48000.0};
    std::atomic<bool> eqEnabled_{false};
    std::atomic<bool> limiterEnabled_{true};
    std::atomic<double> preampDb_{0.0};
    std::atomic<double> balance_{0.0};
    std::array<std::atomic<double>, kEqBandCount> bandGainsDb_{};
    std::atomic<uint64_t> paramVersion_{1};

    // Audio-thread local state
    uint64_t appliedVersion_{0};
    bool cachedEqEnabled_{false};
    bool cachedLimiterEnabled_{true};
    double cachedPreampLinear_{1.0};
    double cachedLeftGain_{1.0};
    double cachedRightGain_{1.0};
    std::array<BiquadCoeffs, kEqBandCount> coeffs_{};
    std::array<BiquadState, kEqBandCount> leftStates_{};
    std::array<BiquadState, kEqBandCount> rightStates_{};
};

} // namespace haudio
