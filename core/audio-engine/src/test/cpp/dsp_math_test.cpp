#include "dsp/DspPipeline.h"
#include "dsp/LockFreeRingBuffer.h"

#include <array>
#include <cassert>
#include <cmath>
#include <cstdint>
#include <iostream>
#include <numbers>
#include <vector>

namespace {

void testFlatEqPassThrough() {
    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(true);
    dsp.setLimiterEnabled(false);
    dsp.setPreampDb(0.0);
    dsp.setBalance(0.0);

    std::array<double, haudio::DspPipeline::kEqBandCount> flatGains{};
    flatGains.fill(0.0);
    dsp.setBandGainsDb(flatGains.data(), flatGains.size());

    constexpr std::size_t kFrames = 1024;
    std::vector<double> input(kFrames * 2, 0.0);
    std::vector<float> output(kFrames * 2, 0.0f);

    for (std::size_t i = 0; i < kFrames; ++i) {
        const double phase = 2.0 * std::numbers::pi * 1000.0 * static_cast<double>(i) / 48000.0;
        input[i * 2] = 0.5 * std::sin(phase);
        input[i * 2 + 1] = -0.35 * std::cos(phase);
    }

    dsp.processStereo(input.data(), output.data(), kFrames);

    for (std::size_t i = 0; i < kFrames * 2; ++i) {
        const double diff = std::abs(static_cast<double>(output[i]) - input[i]);
        assert(diff < 1e-5);
    }
}

void testPeakingBoostAtCenterFrequency() {
    assert(haudio::DspPipeline::kEqFrequenciesHz[10] == 1000.0);

    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(true);
    dsp.setLimiterEnabled(false);
    dsp.setPreampDb(0.0);
    dsp.setBalance(0.0);

    std::array<double, haudio::DspPipeline::kEqBandCount> gains{};
    gains.fill(0.0);
    gains[10] = 6.0; // +6 dB at 1000 Hz
    dsp.setBandGainsDb(gains.data(), gains.size());

    constexpr std::size_t kFrames = 4096;
    constexpr std::size_t kWarmupFrames = 1024;
    std::vector<double> input(kFrames * 2, 0.0);
    std::vector<float> output(kFrames * 2, 0.0f);

    for (std::size_t i = 0; i < kFrames; ++i) {
        const double phase = 2.0 * std::numbers::pi * 1000.0 * static_cast<double>(i) / 48000.0;
        const double sample = 0.25 * std::sin(phase);
        input[i * 2] = sample;
        input[i * 2 + 1] = sample;
    }

    dsp.processStereo(input.data(), output.data(), kFrames);

    double inEnergy = 0.0;
    double outEnergy = 0.0;
    for (std::size_t i = kWarmupFrames; i < kFrames; ++i) {
        const double inS = input[i * 2];
        const double outS = static_cast<double>(output[i * 2]);
        inEnergy += inS * inS;
        outEnergy += outS * outS;
    }

    const double rmsRatio = std::sqrt(outEnergy / inEnergy);
    const double expectedGain = std::pow(10.0, 6.0 / 20.0); // ~1.99526
    assert(std::abs(rmsRatio - expectedGain) < 0.05);
}

void testSoftLimiterCeiling() {
    assert(std::abs(haudio::DspPipeline::softLimit(0.5) - 0.5) < 1e-12);

    // Mild overdrive inside soft-knee region stays strictly inside (threshold, 1.0)
    const double mildPos = haudio::DspPipeline::softLimit(0.995);
    assert(mildPos > haudio::DspPipeline::kLimiterThresholdLinear);
    assert(mildPos < 1.0);
    assert(mildPos < 0.995);

    // Heavy overdrive saturates safely at 0.0 dBFS without exceeding [-1.0, 1.0]
    const double highPos = haudio::DspPipeline::softLimit(3.5);
    const double highNeg = haudio::DspPipeline::softLimit(-3.5);
    assert(highPos > haudio::DspPipeline::kLimiterThresholdLinear);
    assert(highPos <= 1.0);
    assert(highNeg < -haudio::DspPipeline::kLimiterThresholdLinear);
    assert(highNeg >= -1.0);
    assert(std::abs(highPos + highNeg) < 1e-12);

    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(false);
    dsp.setLimiterEnabled(true);
    dsp.setPreampDb(12.0);
    dsp.setBalance(0.0);

    constexpr std::size_t kFrames = 256;
    std::vector<double> input(kFrames * 2, 0.9);
    std::vector<float> output(kFrames * 2, 0.0f);
    dsp.processStereo(input.data(), output.data(), kFrames);

    for (float s : output) {
        assert(s >= -1.0f && s <= 1.0f);
    }
}

void testBalanceControls() {
    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(false);
    dsp.setLimiterEnabled(false);
    dsp.setPreampDb(0.0);
    dsp.setBalance(-1.0);

    std::array<double, 4> input{0.4, 0.4, -0.4, -0.4};
    std::array<float, 4> output{};
    dsp.processStereo(input.data(), output.data(), 2);

    assert(std::abs(output[0] - 0.4f) < 1e-5f);
    assert(std::abs(output[1]) < 1e-6f);

    dsp.setBalance(1.0);
    dsp.processStereo(input.data(), output.data(), 2);
    assert(std::abs(output[0]) < 1e-6f);
    assert(std::abs(output[1] - 0.4f) < 1e-5f);
}

void testTpdfInt16Quantization() {
    uint64_t rng = 0x123456789ABCDEFULL;
    assert(haudio::DspPipeline::quantizeInt16WithTpdf(2.5, rng) == 32767);
    assert(haudio::DspPipeline::quantizeInt16WithTpdf(-2.5, rng) == -32768);

    const int16_t midPos = haudio::DspPipeline::quantizeInt16WithTpdf(0.5, rng);
    const int16_t midNeg = haudio::DspPipeline::quantizeInt16WithTpdf(-0.5, rng);
    assert(midPos >= 16380 && midPos <= 16388);
    assert(midNeg <= -16380 && midNeg >= -16388);

    for (int i = 0; i < 128; ++i) {
        const int16_t zeroSample = haudio::DspPipeline::quantizeInt16WithTpdf(0.0, rng);
        assert(zeroSample >= -1 && zeroSample <= 1);
    }
}

void testParametricEqFilterTypes() {
    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(false);
    dsp.setPeqEnabled(true);
    dsp.setLimiterEnabled(false);
    dsp.setPreampDb(0.0);
    dsp.setBalance(0.0);

    std::array<haudio::PeqBandConfig, haudio::DspPipeline::kPeqBandCount> bands{};
    bands[0] = haudio::PeqBandConfig{100.0, 6.0, 0.707, haudio::EqFilterType::LowShelf, true};
    bands[1] = haudio::PeqBandConfig{2000.0, 6.0, 1.41, haudio::EqFilterType::Peaking, true};
    bands[2] = haudio::PeqBandConfig{4000.0, -6.0, 0.707, haudio::EqFilterType::HighShelf, true};
    dsp.setPeqBands(bands.data(), bands.size());

    auto measureGain = [&dsp](double testFreqHz) {
        dsp.resetFilterStates();
        constexpr std::size_t kFrames = 4096;
        constexpr std::size_t kWarmup = 1024;
        std::vector<double> in(kFrames * 2, 0.0);
        std::vector<double> out(kFrames * 2, 0.0);
        for (std::size_t i = 0; i < kFrames; ++i) {
            const double p = 2.0 * std::numbers::pi * testFreqHz * static_cast<double>(i) / 48000.0;
            const double s = 0.25 * std::sin(p);
            in[i * 2] = s;
            in[i * 2 + 1] = s;
        }
        dsp.processStereoDouble(in.data(), out.data(), kFrames);
        double eIn = 0.0;
        double eOut = 0.0;
        for (std::size_t i = kWarmup; i < kFrames; ++i) {
            eIn += in[i * 2] * in[i * 2];
            eOut += out[i * 2] * out[i * 2];
        }
        return std::sqrt(eOut / eIn);
    };

    assert(measureGain(25.0) > 1.7);
    assert(measureGain(2000.0) > 1.7);
    assert(measureGain(14000.0) < 0.65);

    std::array<haudio::PeqBandConfig, haudio::DspPipeline::kPeqBandCount> passBands{};
    passBands[0] = haudio::PeqBandConfig{1000.0, 0.0, 0.707, haudio::EqFilterType::HighPass, true};
    passBands[1] = haudio::PeqBandConfig{4000.0, 0.0, 0.707, haudio::EqFilterType::LowPass, true};
    dsp.setPeqBands(passBands.data(), passBands.size());

    assert(measureGain(100.0) < 0.15);
    assert(measureGain(2000.0) > 0.85);
    assert(measureGain(12000.0) < 0.2);
}

void testCrossfeedStereoBlend() {
    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(false);
    dsp.setPeqEnabled(false);
    dsp.setLimiterEnabled(false);
    dsp.setCrossfeedEnabled(true);
    dsp.setCrossfeedLevel(0.65);

    constexpr std::size_t kFrames = 2048;
    std::vector<double> input(kFrames * 2, 0.0);
    std::vector<double> output(kFrames * 2, 0.0);
    for (std::size_t i = 0; i < kFrames; ++i) {
        const double phase = 2.0 * std::numbers::pi * 250.0 * static_cast<double>(i) / 48000.0;
        input[i * 2] = 0.5 * std::sin(phase);
        input[i * 2 + 1] = 0.0;
    }

    dsp.processStereoDouble(input.data(), output.data(), kFrames);
    double leftSq = 0.0;
    double rightSq = 0.0;
    for (std::size_t i = 512; i < kFrames; ++i) {
        leftSq += output[i * 2] * output[i * 2];
        rightSq += output[i * 2 + 1] * output[i * 2 + 1];
    }
    assert(rightSq > 0.02 * leftSq);
    assert(leftSq > rightSq);
}

void testReplayGainAndInt24Quantization() {
    haudio::DspPipeline dsp;
    dsp.setSampleRate(48000.0);
    dsp.setEqEnabled(false);
    dsp.setPeqEnabled(false);
    dsp.setLimiterEnabled(false);
    dsp.setPreampDb(0.0);
    dsp.setReplayGainDb(-6.0);
    dsp.setBalance(0.0);

    std::array<double, 4> in{0.8, -0.8, 0.4, -0.4};
    std::array<double, 4> out{};
    dsp.processStereoDouble(in.data(), out.data(), 2);
    const double expectedGain = std::pow(10.0, -6.0 / 20.0);
    assert(std::abs(out[0] - 0.8 * expectedGain) < 1e-6);
    assert(std::abs(out[1] + 0.8 * expectedGain) < 1e-6);

    uint64_t rng = 0xCAFEBABE12345678ULL;
    assert(haudio::DspPipeline::quantizeInt24WithTpdf(2.0, rng) == 8388607);
    assert(haudio::DspPipeline::quantizeInt24WithTpdf(-2.0, rng) == -8388608);
    const int32_t mid24 = haudio::DspPipeline::quantizeInt24WithTpdf(0.5, rng);
    assert(mid24 >= 4194290 && mid24 <= 4194320);
}

void testLockFreeRingBufferSpsc() {
    haudio::LockFreeRingBuffer<double> ring(6);
    assert(ring.capacity() == 8);
    assert(ring.availableRead() == 0);
    assert(ring.availableWrite() == 8);

    const std::array<double, 5> batch1{1.0, 2.0, 3.0, 4.0, 5.0};
    assert(ring.push(batch1.data(), batch1.size()) == 5);
    assert(ring.availableRead() == 5);
    assert(ring.availableWrite() == 3);

    std::array<double, 3> out1{};
    assert(ring.pop(out1.data(), out1.size()) == 3);
    assert(out1[0] == 1.0 && out1[1] == 2.0 && out1[2] == 3.0);

    // Wrap-around push (capacity 8, 2 left inside -> free space = 6)
    const std::array<double, 8> batch2{6.0, 7.0, 8.0, 9.0, 10.0, 11.0, 12.0, 13.0};
    assert(ring.push(batch2.data(), batch2.size()) == 6);
    assert(ring.availableRead() == 8);
    assert(ring.availableWrite() == 0);

    std::array<double, 8> out2{};
    assert(ring.pop(out2.data(), out2.size()) == 8);
    const std::array<double, 8> expected{4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0, 11.0};
    for (std::size_t i = 0; i < expected.size(); ++i) {
        assert(out2[i] == expected[i]);
    }
    assert(ring.availableRead() == 0);
}

} // namespace

int main() {
    testFlatEqPassThrough();
    testPeakingBoostAtCenterFrequency();
    testSoftLimiterCeiling();
    testBalanceControls();
    testTpdfInt16Quantization();
    testParametricEqFilterTypes();
    testCrossfeedStereoBlend();
    testReplayGainAndInt24Quantization();
    testLockFreeRingBufferSpsc();
    std::cout << "All hAudio C++20 DSP unit tests passed.\n";
    return 0;
}
