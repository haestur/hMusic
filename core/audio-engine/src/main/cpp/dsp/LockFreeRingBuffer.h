#pragma once

#include <algorithm>
#include <atomic>
#include <cstddef>
#include <vector>

namespace haudio {

// Lock-free Single-Producer Single-Consumer (SPSC) ring buffer.
// Capacity is rounded up to the next power of two at construction; zero allocations on push/pop.
template <typename T>
class LockFreeRingBuffer final {
public:
    explicit LockFreeRingBuffer(std::size_t requestedCapacity)
        : capacity_(nextPowerOfTwo(std::max<std::size_t>(2, requestedCapacity))),
          mask_(capacity_ - 1),
          buffer_(capacity_, T{}) {}

    LockFreeRingBuffer(const LockFreeRingBuffer&) = delete;
    LockFreeRingBuffer& operator=(const LockFreeRingBuffer&) = delete;

    [[nodiscard]] std::size_t capacity() const noexcept {
        return capacity_;
    }

    [[nodiscard]] std::size_t availableRead() const noexcept {
        const std::size_t writeIdx = writeIndex_.load(std::memory_order_acquire);
        const std::size_t readIdx = readIndex_.load(std::memory_order_relaxed);
        return writeIdx - readIdx;
    }

    [[nodiscard]] std::size_t availableWrite() const noexcept {
        const std::size_t readIdx = readIndex_.load(std::memory_order_acquire);
        const std::size_t writeIdx = writeIndex_.load(std::memory_order_relaxed);
        return capacity_ - (writeIdx - readIdx);
    }

    // Producer-only
    std::size_t push(const T* data, std::size_t count) noexcept {
        if (data == nullptr || count == 0) {
            return 0;
        }
        const std::size_t writeIdx = writeIndex_.load(std::memory_order_relaxed);
        const std::size_t readIdx = readIndex_.load(std::memory_order_acquire);
        const std::size_t freeSpace = capacity_ - (writeIdx - readIdx);
        const std::size_t toWrite = std::min(count, freeSpace);

        for (std::size_t i = 0; i < toWrite; ++i) {
            buffer_[(writeIdx + i) & mask_] = data[i];
        }

        writeIndex_.store(writeIdx + toWrite, std::memory_order_release);
        return toWrite;
    }

    // Consumer-only
    std::size_t pop(T* data, std::size_t count) noexcept {
        if (data == nullptr || count == 0) {
            return 0;
        }
        const std::size_t readIdx = readIndex_.load(std::memory_order_relaxed);
        const std::size_t writeIdx = writeIndex_.load(std::memory_order_acquire);
        const std::size_t available = writeIdx - readIdx;
        const std::size_t toRead = std::min(count, available);

        for (std::size_t i = 0; i < toRead; ++i) {
            data[i] = buffer_[(readIdx + i) & mask_];
        }

        readIndex_.store(readIdx + toRead, std::memory_order_release);
        return toRead;
    }

    // Must only be called when neither producer nor consumer is concurrently accessing the buffer.
    void reset() noexcept {
        readIndex_.store(0, std::memory_order_relaxed);
        writeIndex_.store(0, std::memory_order_relaxed);
    }

private:
    static constexpr std::size_t nextPowerOfTwo(std::size_t value) noexcept {
        std::size_t power = 2;
        while (power < value) {
            power <<= 1;
        }
        return power;
    }

    const std::size_t capacity_;
    const std::size_t mask_;
    std::vector<T> buffer_;

    alignas(64) std::atomic<std::size_t> writeIndex_{0};
    alignas(64) std::atomic<std::size_t> readIndex_{0};
};

} // namespace haudio
