#include "decoder/FFmpegDecoder.h"

#include <algorithm>
#include <cerrno>
#include <sys/stat.h>
#include <unistd.h>

extern "C" {
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
}

namespace haudio {

namespace {
constexpr int kAvioBufferSize = 32 * 1024;
} // namespace

void FFmpegDecoder::AvIoDeleter::operator()(AVIOContext* ctx) const noexcept {
    if (ctx != nullptr) {
        av_freep(&ctx->buffer);
        avio_context_free(&ctx);
    }
}

void FFmpegDecoder::AvFormatDeleter::operator()(AVFormatContext* ctx) const noexcept {
    if (ctx != nullptr) {
        avformat_close_input(&ctx);
    }
}

void FFmpegDecoder::AvCodecDeleter::operator()(AVCodecContext* ctx) const noexcept {
    if (ctx != nullptr) {
        avcodec_free_context(&ctx);
    }
}

void FFmpegDecoder::AvFrameDeleter::operator()(AVFrame* frame) const noexcept {
    if (frame != nullptr) {
        av_frame_free(&frame);
    }
}

void FFmpegDecoder::AvPacketDeleter::operator()(AVPacket* packet) const noexcept {
    if (packet != nullptr) {
        av_packet_free(&packet);
    }
}

void FFmpegDecoder::SwrDeleter::operator()(SwrContext* swr) const noexcept {
    if (swr != nullptr) {
        swr_free(&swr);
    }
}

FFmpegDecoder::FFmpegDecoder(FFmpegDecoder&& other) noexcept
    : fdCtx_(std::move(other.fdCtx_)),
      avioCtx_(std::move(other.avioCtx_)),
      formatCtx_(std::move(other.formatCtx_)),
      codecCtx_(std::move(other.codecCtx_)),
      frame_(std::move(other.frame_)),
      packet_(std::move(other.packet_)),
      swrCtx_(std::move(other.swrCtx_)),
      audioStreamIndex_(other.audioStreamIndex_),
      outputSampleRateHz_(other.outputSampleRateHz_),
      decoderFlushed_(other.decoderFlushed_),
      streamInfo_(std::move(other.streamInfo_)) {
    other.audioStreamIndex_ = -1;
    other.decoderFlushed_ = false;
    other.streamInfo_ = DecodedStreamInfo{};
}

FFmpegDecoder& FFmpegDecoder::operator=(FFmpegDecoder&& other) noexcept {
    if (this != &other) {
        close();
        fdCtx_ = std::move(other.fdCtx_);
        avioCtx_ = std::move(other.avioCtx_);
        formatCtx_ = std::move(other.formatCtx_);
        codecCtx_ = std::move(other.codecCtx_);
        frame_ = std::move(other.frame_);
        packet_ = std::move(other.packet_);
        swrCtx_ = std::move(other.swrCtx_);
        audioStreamIndex_ = other.audioStreamIndex_;
        outputSampleRateHz_ = other.outputSampleRateHz_;
        decoderFlushed_ = other.decoderFlushed_;
        streamInfo_ = std::move(other.streamInfo_);

        other.audioStreamIndex_ = -1;
        other.decoderFlushed_ = false;
        other.streamInfo_ = DecodedStreamInfo{};
    }
    return *this;
}

FFmpegDecoder::~FFmpegDecoder() {
    close();
}

int FFmpegDecoder::readPacketCallback(void* opaque, uint8_t* buf, int bufSize) {
    auto* fdCtx = static_cast<FdContext*>(opaque);
    if (fdCtx == nullptr || fdCtx->fd < 0 || buf == nullptr || bufSize <= 0) {
        return AVERROR(EINVAL);
    }

    ssize_t bytesRead = -1;
    do {
        bytesRead = ::read(fdCtx->fd, buf, static_cast<size_t>(bufSize));
    } while (bytesRead < 0 && errno == EINTR);

    if (bytesRead == 0) {
        return AVERROR_EOF;
    }
    if (bytesRead < 0) {
        return AVERROR(errno);
    }
    return static_cast<int>(bytesRead);
}

int64_t FFmpegDecoder::seekCallback(void* opaque, int64_t offset, int whence) {
    auto* fdCtx = static_cast<FdContext*>(opaque);
    if (fdCtx == nullptr || fdCtx->fd < 0) {
        return AVERROR(EINVAL);
    }

    if ((whence & AVSEEK_SIZE) != 0) {
        struct stat64 st {};
        if (::fstat64(fdCtx->fd, &st) == 0 && st.st_size > 0) {
            return static_cast<int64_t>(st.st_size);
        }
        const off64_t current = ::lseek64(fdCtx->fd, 0, SEEK_CUR);
        if (current < 0) {
            return AVERROR(errno);
        }
        const off64_t end = ::lseek64(fdCtx->fd, 0, SEEK_END);
        ::lseek64(fdCtx->fd, current, SEEK_SET);
        return (end >= 0) ? static_cast<int64_t>(end) : AVERROR(errno);
    }

    const int seekWhence = whence & ~AVSEEK_FORCE;
    const off64_t result = ::lseek64(fdCtx->fd, static_cast<off64_t>(offset), seekWhence);
    if (result < 0) {
        return AVERROR(errno);
    }
    return static_cast<int64_t>(result);
}

bool FFmpegDecoder::openFd(int fd) {
    close();
    if (fd < 0) {
        return false;
    }

    const int dupFd = ::dup(fd);
    if (dupFd < 0) {
        return false;
    }
    const bool isSeekable = (::lseek64(dupFd, 0, SEEK_CUR) >= 0);
    if (isSeekable) {
        ::lseek64(dupFd, 0, SEEK_SET);
    }

    fdCtx_ = std::make_unique<FdContext>(FdContext{dupFd});

    auto* avioBuffer = static_cast<uint8_t*>(av_malloc(kAvioBufferSize));
    if (avioBuffer == nullptr) {
        close();
        return false;
    }

    AVIOContext* rawAvio = avio_alloc_context(
        avioBuffer,
        kAvioBufferSize,
        0,
        fdCtx_.get(),
        &FFmpegDecoder::readPacketCallback,
        nullptr,
        &FFmpegDecoder::seekCallback
    );
    if (rawAvio == nullptr) {
        av_free(avioBuffer);
        close();
        return false;
    }
    rawAvio->seekable = isSeekable ? AVIO_SEEKABLE_NORMAL : 0;
    avioCtx_.reset(rawAvio);

    AVFormatContext* rawFmt = avformat_alloc_context();
    if (rawFmt == nullptr) {
        close();
        return false;
    }
    rawFmt->pb = avioCtx_.get();
    rawFmt->flags |= AVFMT_FLAG_CUSTOM_IO;

    if (avformat_open_input(&rawFmt, nullptr, nullptr, nullptr) < 0) {
        // avformat_open_input frees rawFmt on failure
        close();
        return false;
    }
    formatCtx_.reset(rawFmt);

    if (avformat_find_stream_info(formatCtx_.get(), nullptr) < 0) {
        close();
        return false;
    }

    const AVCodec* decoder = nullptr;
    audioStreamIndex_ = av_find_best_stream(formatCtx_.get(), AVMEDIA_TYPE_AUDIO, -1, -1, &decoder, 0);
    if (audioStreamIndex_ < 0 || decoder == nullptr) {
        close();
        return false;
    }

    AVStream* stream = formatCtx_->streams[audioStreamIndex_];
    AVCodecContext* rawCodec = avcodec_alloc_context3(decoder);
    if (rawCodec == nullptr) {
        close();
        return false;
    }
    codecCtx_.reset(rawCodec);

    if (avcodec_parameters_to_context(codecCtx_.get(), stream->codecpar) < 0) {
        close();
        return false;
    }

    if (avcodec_open2(codecCtx_.get(), decoder, nullptr) < 0) {
        close();
        return false;
    }

    frame_.reset(av_frame_alloc());
    packet_.reset(av_packet_alloc());
    if (!frame_ || !packet_) {
        close();
        return false;
    }

    const std::string codecName = decoder->name != nullptr ? std::string(decoder->name) : std::string("unknown");
    const bool isDsdCodec = codecName.rfind("dsd_", 0) == 0;
    const int32_t pcmSampleRate = std::max(8000, codecCtx_->sample_rate);
    const int32_t displaySampleRate = isDsdCodec ? (pcmSampleRate * 8) : pcmSampleRate;
    const int32_t channels = std::max(1, codecCtx_->ch_layout.nb_channels);

    int32_t bitDepth = isDsdCodec ? 1 : stream->codecpar->bits_per_raw_sample;
    if (bitDepth <= 0) {
        bitDepth = codecCtx_->bits_per_raw_sample;
    }
    if (bitDepth <= 0) {
        bitDepth = stream->codecpar->bits_per_coded_sample;
    }
    if (bitDepth <= 0) {
        bitDepth = av_get_bits_per_sample(stream->codecpar->codec_id);
    }
    if (bitDepth <= 0) {
        const int bytesPerSample = av_get_bytes_per_sample(codecCtx_->sample_fmt);
        bitDepth = (bytesPerSample > 0) ? bytesPerSample * 8 : 16;
    }

    int64_t bitrate = stream->codecpar->bit_rate;
    if (bitrate <= 0) {
        bitrate = formatCtx_->bit_rate;
    }

    int64_t durationMs = 0;
    if (stream->duration != AV_NOPTS_VALUE && stream->duration > 0) {
        durationMs = av_rescale_q(stream->duration, stream->time_base, AVRational{1, 1000});
    } else if (formatCtx_->duration != AV_NOPTS_VALUE && formatCtx_->duration > 0) {
        durationMs = formatCtx_->duration / (AV_TIME_BASE / 1000);
    }

    streamInfo_ = DecodedStreamInfo{
        .codecName = codecName,
        .sampleRateHz = displaySampleRate,
        .bitDepth = bitDepth,
        .channels = channels,
        .bitrateKbps = static_cast<int32_t>(std::max<int64_t>(0, bitrate / 1000)),
        .durationMs = std::max<int64_t>(0, durationMs),
    };

    decoderFlushed_ = false;
    if (!initResampler(pcmSampleRate)) {
        close();
        return false;
    }

    return true;
}

void FFmpegDecoder::close() {
    swrCtx_.reset();
    packet_.reset();
    frame_.reset();
    codecCtx_.reset();
    formatCtx_.reset();
    avioCtx_.reset();
    if (fdCtx_ && fdCtx_->fd >= 0) {
        ::close(fdCtx_->fd);
        fdCtx_->fd = -1;
    }
    fdCtx_.reset();
    audioStreamIndex_ = -1;
    decoderFlushed_ = false;
    streamInfo_ = DecodedStreamInfo{};
}

bool FFmpegDecoder::configureOutputSampleRate(int32_t outputSampleRateHz) {
    if (!isOpen() || outputSampleRateHz <= 0) {
        return false;
    }
    if (outputSampleRateHz == outputSampleRateHz_ && swrCtx_ != nullptr) {
        return true;
    }
    return initResampler(outputSampleRateHz);
}

bool FFmpegDecoder::initResampler(int32_t targetSampleRateHz) {
    if (!codecCtx_) {
        return false;
    }

    AVChannelLayout inLayout{};
    if (codecCtx_->ch_layout.nb_channels > 0) {
        av_channel_layout_copy(&inLayout, &codecCtx_->ch_layout);
    } else {
        av_channel_layout_default(&inLayout, std::max(1, streamInfo_.channels));
    }

    AVChannelLayout outLayout = AV_CHANNEL_LAYOUT_STEREO;
    SwrContext* rawSwr = nullptr;
    const int allocRes = swr_alloc_set_opts2(
        &rawSwr,
        &outLayout,
        AV_SAMPLE_FMT_DBL,
        targetSampleRateHz,
        &inLayout,
        codecCtx_->sample_fmt,
        std::max(8000, codecCtx_->sample_rate),
        0,
        nullptr
    );
    av_channel_layout_uninit(&inLayout);
    av_channel_layout_uninit(&outLayout);

    if (allocRes < 0 || rawSwr == nullptr) {
        return false;
    }

    if (swr_init(rawSwr) < 0) {
        swr_free(&rawSwr);
        return false;
    }

    swrCtx_.reset(rawSwr);
    outputSampleRateHz_ = targetSampleRateHz;
    return true;
}

DecodeStatus FFmpegDecoder::decodeNext(std::vector<double>& outInterleavedStereo) {
    outInterleavedStereo.clear();
    if (!isOpen() || !swrCtx_) {
        return DecodeStatus::ERROR;
    }

    while (true) {
        const int receiveRet = avcodec_receive_frame(codecCtx_.get(), frame_.get());
        if (receiveRet == 0) {
            convertFrame(frame_.get(), outInterleavedStereo);
            av_frame_unref(frame_.get());
            if (!outInterleavedStereo.empty()) {
                return DecodeStatus::OK;
            }
            continue;
        }

        if (receiveRet == AVERROR_EOF) {
            drainResampler(outInterleavedStereo);
            return outInterleavedStereo.empty() ? DecodeStatus::EOF_REACHED : DecodeStatus::OK;
        }

        if (receiveRet != AVERROR(EAGAIN)) {
            return DecodeStatus::ERROR;
        }

        if (decoderFlushed_) {
            return DecodeStatus::EOF_REACHED;
        }

        const int readRet = av_read_frame(formatCtx_.get(), packet_.get());
        if (readRet == AVERROR_EOF) {
            avcodec_send_packet(codecCtx_.get(), nullptr);
            decoderFlushed_ = true;
            continue;
        }
        if (readRet < 0) {
            return DecodeStatus::ERROR;
        }

        if (packet_->stream_index == audioStreamIndex_) {
            const int sendRet = avcodec_send_packet(codecCtx_.get(), packet_.get());
            av_packet_unref(packet_.get());
            if (sendRet < 0 && sendRet != AVERROR(EAGAIN)) {
                return DecodeStatus::ERROR;
            }
        } else {
            av_packet_unref(packet_.get());
        }
    }
}

void FFmpegDecoder::convertFrame(const AVFrame* frame, std::vector<double>& outInterleavedStereo) {
    const int64_t delay = swr_get_delay(swrCtx_.get(), std::max(8000, codecCtx_->sample_rate));
    const int maxOutSamples = static_cast<int>(
        av_rescale_rnd(
            delay + frame->nb_samples,
            outputSampleRateHz_,
            std::max(8000, codecCtx_->sample_rate),
            AV_ROUND_UP
        )
    );
    if (maxOutSamples <= 0) {
        return;
    }

    const std::size_t oldSize = outInterleavedStereo.size();
    outInterleavedStereo.resize(oldSize + static_cast<std::size_t>(maxOutSamples) * 2);

    auto* outPtr = reinterpret_cast<uint8_t*>(outInterleavedStereo.data() + oldSize);
    const int convertedSamples = swr_convert(
        swrCtx_.get(),
        &outPtr,
        maxOutSamples,
        const_cast<const uint8_t**>(frame->extended_data),
        frame->nb_samples
    );

    if (convertedSamples > 0) {
        outInterleavedStereo.resize(oldSize + static_cast<std::size_t>(convertedSamples) * 2);
    } else {
        outInterleavedStereo.resize(oldSize);
    }
}

void FFmpegDecoder::drainResampler(std::vector<double>& outInterleavedStereo) {
    const int remaining = static_cast<int>(
        swr_get_out_samples(swrCtx_.get(), 0)
    );
    if (remaining <= 0) {
        return;
    }
    const std::size_t oldSize = outInterleavedStereo.size();
    outInterleavedStereo.resize(oldSize + static_cast<std::size_t>(remaining) * 2);
    auto* outPtr = reinterpret_cast<uint8_t*>(outInterleavedStereo.data() + oldSize);
    const int flushed = swr_convert(swrCtx_.get(), &outPtr, remaining, nullptr, 0);
    if (flushed > 0) {
        outInterleavedStereo.resize(oldSize + static_cast<std::size_t>(flushed) * 2);
    } else {
        outInterleavedStereo.resize(oldSize);
    }
}

bool FFmpegDecoder::seekToMs(int64_t positionMs) {
    if (!isOpen() || audioStreamIndex_ < 0) {
        return false;
    }

    const int64_t clampedMs = std::max<int64_t>(0, positionMs);
    AVStream* stream = formatCtx_->streams[audioStreamIndex_];
    const int64_t targetPts = av_rescale_q(clampedMs, AVRational{1, 1000}, stream->time_base);

    if (av_seek_frame(formatCtx_.get(), audioStreamIndex_, targetPts, AVSEEK_FLAG_BACKWARD) < 0) {
        return false;
    }

    avcodec_flush_buffers(codecCtx_.get());
    decoderFlushed_ = false;
    initResampler(outputSampleRateHz_);
    return true;
}

} // namespace haudio
