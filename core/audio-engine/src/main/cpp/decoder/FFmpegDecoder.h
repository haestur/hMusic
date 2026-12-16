#pragma once

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/avutil.h>
#include <libswresample/swresample.h>
}

namespace haudio {

struct DecodedStreamInfo {
    std::string codecName;
    int32_t sampleRateHz = 0;
    int32_t bitDepth = 0;
    int32_t channels = 0;
    int32_t bitrateKbps = 0;
    int64_t durationMs = 0;
};

enum class DecodeStatus {
    OK,
    EOF_REACHED,
    ERROR,
};

class FFmpegDecoder final {
public:
    FFmpegDecoder() = default;
    ~FFmpegDecoder();

    FFmpegDecoder(const FFmpegDecoder&) = delete;
    FFmpegDecoder& operator=(const FFmpegDecoder&) = delete;
    FFmpegDecoder(FFmpegDecoder&& other) noexcept;
    FFmpegDecoder& operator=(FFmpegDecoder&& other) noexcept;

    bool openFd(int fd);
    void close();

    bool configureOutputSampleRate(int32_t outputSampleRateHz);
    DecodeStatus decodeNext(std::vector<double>& outInterleavedStereo);
    bool seekToMs(int64_t positionMs);

    [[nodiscard]] bool isOpen() const noexcept { return formatCtx_ != nullptr && codecCtx_ != nullptr; }
    [[nodiscard]] const DecodedStreamInfo& streamInfo() const noexcept { return streamInfo_; }

private:
    struct AvIoDeleter {
        void operator()(AVIOContext* ctx) const noexcept;
    };
    struct AvFormatDeleter {
        void operator()(AVFormatContext* ctx) const noexcept;
    };
    struct AvCodecDeleter {
        void operator()(AVCodecContext* ctx) const noexcept;
    };
    struct AvFrameDeleter {
        void operator()(AVFrame* frame) const noexcept;
    };
    struct AvPacketDeleter {
        void operator()(AVPacket* packet) const noexcept;
    };
    struct SwrDeleter {
        void operator()(SwrContext* swr) const noexcept;
    };

    struct FdContext {
        int fd = -1;
    };

    static int readPacketCallback(void* opaque, uint8_t* buf, int bufSize);
    static int64_t seekCallback(void* opaque, int64_t offset, int whence);

    bool initResampler(int32_t targetSampleRateHz);
    void convertFrame(const AVFrame* frame, std::vector<double>& outInterleavedStereo);
    void drainResampler(std::vector<double>& outInterleavedStereo);

    std::unique_ptr<FdContext> fdCtx_;
    std::unique_ptr<AVIOContext, AvIoDeleter> avioCtx_;
    std::unique_ptr<AVFormatContext, AvFormatDeleter> formatCtx_;
    std::unique_ptr<AVCodecContext, AvCodecDeleter> codecCtx_;
    std::unique_ptr<AVFrame, AvFrameDeleter> frame_;
    std::unique_ptr<AVPacket, AvPacketDeleter> packet_;
    std::unique_ptr<SwrContext, SwrDeleter> swrCtx_;

    int audioStreamIndex_{-1};
    int32_t outputSampleRateHz_{48000};
    bool decoderFlushed_{false};
    DecodedStreamInfo streamInfo_{};
};

} // namespace haudio
