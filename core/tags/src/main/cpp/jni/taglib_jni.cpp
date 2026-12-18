#include <jni.h>
#include <algorithm>
#include <array>
#include <cctype>
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

#include <taglib/aifffile.h>
#include <taglib/apefile.h>
#include <taglib/apetag.h>
#include <taglib/attachedpictureframe.h>
#include <taglib/commentsframe.h>
#include <taglib/fileref.h>
#include <taglib/flacfile.h>
#include <taglib/flacpicture.h>
#include <taglib/id3v2framefactory.h>
#include <taglib/id3v2header.h>
#include <taglib/id3v2tag.h>
#include <taglib/mp4coverart.h>
#include <taglib/mp4file.h>
#include <taglib/mp4item.h>
#include <taglib/mp4tag.h>
#include <taglib/mpegfile.h>
#include <taglib/opusfile.h>
#include <taglib/tbytevector.h>
#include <taglib/textidentificationframe.h>
#include <taglib/tpropertymap.h>
#include <taglib/tstring.h>
#include <taglib/unsynchronizedlyricsframe.h>
#include <taglib/vorbisfile.h>
#include <taglib/wavfile.h>
#include <taglib/wavpackfile.h>
#include <taglib/xiphcomment.h>

namespace {

thread_local std::string gLastTagError;

void setLastError(const std::string& message) {
    gLastTagError = message;
}

std::string jstringToUtf8(JNIEnv* env, jstring value) {
    if (value == nullptr) {
        return {};
    }
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) {
        return {};
    }
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

std::string toLowerAscii(std::string value) {
    std::transform(
        value.begin(),
        value.end(),
        value.begin(),
        [](unsigned char c) { return static_cast<char>(std::tolower(c)); }
    );
    return value;
}

bool isMp3Extension(const std::string& path) {
    const std::string ext = toLowerAscii(std::filesystem::path(path).extension().string());
    return ext == ".mp3";
}

std::string buildTmpPathSameExtension(const std::string& targetPath) {
    const std::filesystem::path p(targetPath);
    const std::filesystem::path parent = p.parent_path();
    const std::string stem = p.stem().string();
    const std::string ext = p.extension().string();
    const std::string name = stem + ".haudio_tmp" + ext;
    return parent.empty() ? name : (parent / name).string();
}

std::string firstProperty(const TagLib::PropertyMap& props, const char* key) {
    const TagLib::String tKey(key, TagLib::String::UTF8);
    if (!props.contains(tKey) || props[tKey].isEmpty()) {
        return {};
    }
    return props[tKey].front().to8Bit(true);
}

void setOrEraseProperty(TagLib::PropertyMap& props, const char* key, const std::string& val) {
    const TagLib::String tKey(key, TagLib::String::UTF8);
    if (val.empty()) {
        props.erase(tKey);
    } else {
        props.replace(tKey, TagLib::String(val, TagLib::String::UTF8));
    }
}

void setId3v2TextFrame(
    TagLib::ID3v2::Tag* tag,
    const char* frameId,
    const std::string& utf8Value
) {
    const TagLib::ByteVector id(frameId);
    tag->removeFrames(id);
    if (!utf8Value.empty()) {
        auto* frame = new TagLib::ID3v2::TextIdentificationFrame(id, TagLib::String::UTF16);
        frame->setText(TagLib::String(utf8Value, TagLib::String::UTF8));
        tag->addFrame(frame);
    }
}

TagLib::ByteVector extractEmbeddedArtwork(const std::string& path) {
    TagLib::MPEG::File mpegFile(path.c_str(), false);
    if (mpegFile.isValid() && mpegFile.ID3v2Tag() != nullptr) {
        const auto frames = mpegFile.ID3v2Tag()->frameListMap()["APIC"];
        if (!frames.isEmpty()) {
            auto* pic = dynamic_cast<TagLib::ID3v2::AttachedPictureFrame*>(frames.front());
            if (pic != nullptr) {
                return pic->picture();
            }
        }
    }

    TagLib::FLAC::File flacFile(path.c_str(), false);
    if (flacFile.isValid()) {
        const auto pics = flacFile.pictureList();
        if (!pics.isEmpty() && pics.front() != nullptr) {
            return pics.front()->data();
        }
    }

    TagLib::MP4::File mp4File(path.c_str(), false);
    if (mp4File.isValid() && mp4File.tag() != nullptr) {
        const auto& items = mp4File.tag()->itemMap();
        if (items.contains("covr")) {
            const auto list = items["covr"].toCoverArtList();
            if (!list.isEmpty()) {
                return list.front().data();
            }
        }
    }

    TagLib::Ogg::Opus::File opusFile(path.c_str(), false);
    if (opusFile.isValid() && opusFile.tag() != nullptr) {
        const auto pics = opusFile.tag()->pictureList();
        if (!pics.isEmpty() && pics.front() != nullptr) {
            return pics.front()->data();
        }
    }

    TagLib::Ogg::Vorbis::File vorbisFile(path.c_str(), false);
    if (vorbisFile.isValid() && vorbisFile.tag() != nullptr) {
        const auto pics = vorbisFile.tag()->pictureList();
        if (!pics.isEmpty() && pics.front() != nullptr) {
            return pics.front()->data();
        }
    }

    return {};
}

const char* detectImageMimeType(const TagLib::ByteVector& artworkBytes) {
    const bool isPng = artworkBytes.size() >= 4 &&
        static_cast<unsigned char>(artworkBytes[0]) == 0x89 &&
        artworkBytes[1] == 'P' &&
        artworkBytes[2] == 'N' &&
        artworkBytes[3] == 'G';
    return isPng ? "image/png" : "image/jpeg";
}

bool writeMp3AtomicTags(
    const std::string& tmpPath,
    const std::string& sTitle,
    const std::string& sArtist,
    const std::string& sAlbum,
    const std::string& sAlbumArtist,
    jint year,
    const std::string& sGenre,
    jint trackNumber,
    jint discNumber,
    const std::string& sComment,
    const std::string& sLyrics,
    const TagLib::ByteVector& artVec,
    bool removeArtwork
) {
    TagLib::ID3v2::FrameFactory::instance()->setDefaultTextEncoding(TagLib::String::UTF16);
    TagLib::MPEG::File file(tmpPath.c_str(), false);
    if (!file.isValid()) {
        setLastError("invalid MPEG header or mismatched container");
        return false;
    }
    if (file.readOnly()) {
        setLastError("file not readable/writable");
        return false;
    }

    TagLib::ID3v2::Tag* id3v2 = file.ID3v2Tag(true);
    if (id3v2 == nullptr) {
        setLastError("unable to allocate ID3v2 header");
        return false;
    }

    id3v2->setTitle(TagLib::String(sTitle, TagLib::String::UTF8));
    id3v2->setArtist(TagLib::String(sArtist, TagLib::String::UTF8));
    id3v2->setAlbum(TagLib::String(sAlbum, TagLib::String::UTF8));
    id3v2->setGenre(TagLib::String(sGenre, TagLib::String::UTF8));
    id3v2->setYear(year > 0 ? static_cast<unsigned int>(year) : 0);
    id3v2->setTrack(trackNumber > 0 ? static_cast<unsigned int>(trackNumber) : 0);

    setId3v2TextFrame(id3v2, "TPE2", sAlbumArtist);
    setId3v2TextFrame(id3v2, "TPOS", discNumber > 0 ? std::to_string(discNumber) : "");

    id3v2->removeFrames("COMM");
    if (!sComment.empty()) {
        auto* comm = new TagLib::ID3v2::CommentsFrame(TagLib::String::UTF16);
        comm->setText(TagLib::String(sComment, TagLib::String::UTF8));
        id3v2->addFrame(comm);
    }

    id3v2->removeFrames("USLT");
    if (!sLyrics.empty()) {
        auto* uslt = new TagLib::ID3v2::UnsynchronizedLyricsFrame(TagLib::String::UTF16);
        uslt->setText(TagLib::String(sLyrics, TagLib::String::UTF8));
        id3v2->addFrame(uslt);
    }

    if (removeArtwork || !artVec.isEmpty()) {
        id3v2->removeFrames("APIC");
        if (!removeArtwork && !artVec.isEmpty()) {
            auto* apic = new TagLib::ID3v2::AttachedPictureFrame();
            apic->setTextEncoding(TagLib::String::UTF16);
            apic->setMimeType(detectImageMimeType(artVec));
            apic->setType(TagLib::ID3v2::AttachedPictureFrame::FrontCover);
            apic->setPicture(artVec);
            id3v2->addFrame(apic);
        }
    }

    if (!file.save(TagLib::MPEG::File::ID3v2, TagLib::File::StripNone, TagLib::ID3v2::v3)) {
        setLastError("TagLib MPEG ID3v2.3 save failed");
        return false;
    }
    return true;
}

bool applyArtworkUpdateNonMp3(
    const std::string& path,
    const TagLib::ByteVector& artworkBytes,
    bool removeArtwork
) {
    if (!removeArtwork && artworkBytes.isEmpty()) {
        return true;
    }

    const char* mime = detectImageMimeType(artworkBytes);
    const bool isPng = std::strcmp(mime, "image/png") == 0;

    // FLAC
    {
        TagLib::FLAC::File file(path.c_str(), false);
        if (file.isValid()) {
            if (file.readOnly()) {
                setLastError("FLAC file is read-only");
                return false;
            }
            file.removePictures();
            if (!removeArtwork) {
                auto* pic = new TagLib::FLAC::Picture();
                pic->setType(TagLib::FLAC::Picture::FrontCover);
                pic->setMimeType(mime);
                pic->setData(artworkBytes);
                file.addPicture(pic);
            }
            if (!file.save()) {
                setLastError("FLAC artwork save failed");
                return false;
            }
            return true;
        }
    }

    // MP4 / M4A / ALAC
    {
        TagLib::MP4::File file(path.c_str(), false);
        if (file.isValid() && file.tag() != nullptr) {
            if (file.readOnly()) {
                setLastError("MP4 file is read-only");
                return false;
            }
            auto* tag = file.tag();
            tag->removeItem("covr");
            if (!removeArtwork) {
                const auto fmt = isPng ? TagLib::MP4::CoverArt::PNG : TagLib::MP4::CoverArt::JPEG;
                TagLib::MP4::CoverArtList artList;
                artList.append(TagLib::MP4::CoverArt(fmt, artworkBytes));
                tag->setItem("covr", TagLib::MP4::Item(artList));
            }
            if (!file.save()) {
                setLastError("MP4 artwork save failed");
                return false;
            }
            return true;
        }
    }

    // Ogg Opus
    {
        TagLib::Ogg::Opus::File file(path.c_str(), false);
        if (file.isValid() && file.tag() != nullptr) {
            if (file.readOnly()) {
                setLastError("Opus file is read-only");
                return false;
            }
            auto* xiph = file.tag();
            xiph->removeAllPictures();
            if (!removeArtwork) {
                auto* pic = new TagLib::FLAC::Picture();
                pic->setType(TagLib::FLAC::Picture::FrontCover);
                pic->setMimeType(mime);
                pic->setData(artworkBytes);
                xiph->addPicture(pic);
            }
            if (!file.save()) {
                setLastError("Opus artwork save failed");
                return false;
            }
            return true;
        }
    }

    // Ogg Vorbis
    {
        TagLib::Ogg::Vorbis::File file(path.c_str(), false);
        if (file.isValid() && file.tag() != nullptr) {
            if (file.readOnly()) {
                setLastError("Vorbis file is read-only");
                return false;
            }
            auto* xiph = file.tag();
            xiph->removeAllPictures();
            if (!removeArtwork) {
                auto* pic = new TagLib::FLAC::Picture();
                pic->setType(TagLib::FLAC::Picture::FrontCover);
                pic->setMimeType(mime);
                pic->setData(artworkBytes);
                xiph->addPicture(pic);
            }
            if (!file.save()) {
                setLastError("Vorbis artwork save failed");
                return false;
            }
            return true;
        }
    }

    return true;
}

std::string readLyricsFromFile(const std::string& path, const TagLib::PropertyMap& props) {
    TagLib::MPEG::File mpegFile(path.c_str(), false);
    if (mpegFile.isValid() && mpegFile.ID3v2Tag() != nullptr) {
        const auto frames = mpegFile.ID3v2Tag()->frameListMap()["USLT"];
        if (!frames.isEmpty()) {
            return frames.front()->toString().to8Bit(true);
        }
    }
    std::string lyrics = firstProperty(props, "LYRICS");
    if (lyrics.empty()) {
        lyrics = firstProperty(props, "UNSYNCEDLYRICS");
    }
    return lyrics;
}

bool copyFileBytes(const std::string& src, const std::string& dst) {
    std::ifstream in(src, std::ios::binary);
    if (!in.is_open()) {
        setLastError("source file not readable");
        return false;
    }
    std::ofstream out(dst, std::ios::binary | std::ios::trunc);
    if (!out.is_open()) {
        setLastError("staging tmp file not writable");
        return false;
    }
    out << in.rdbuf();
    out.flush();
    if (!out.good()) {
        setLastError("error writing staging tmp copy");
        return false;
    }
    return true;
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeGetBackendInfo(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string info = "TagLib 1.13.1 C++20 (ID3v2.3 UTF-16 / Vorbis / MP4 / APE)";
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeGetLastError(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF(gLastTagError.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeHasTagSupport(
    JNIEnv* env,
    jobject /* thiz */,
    jstring filePath
) {
    const std::string path = jstringToUtf8(env, filePath);
    if (path.empty()) return JNI_FALSE;
    if (isMp3Extension(path)) {
        TagLib::MPEG::File mpeg(path.c_str(), false);
        return mpeg.isValid() ? JNI_TRUE : JNI_FALSE;
    }
    TagLib::FileRef ref(path.c_str(), false);
    return (!ref.isNull() && ref.tag() != nullptr) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeReadTags(
    JNIEnv* env,
    jobject /* thiz */,
    jstring filePath
) {
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(10, stringClass, env->NewStringUTF(""));
    const std::string path = jstringToUtf8(env, filePath);
    if (path.empty()) return result;

    if (isMp3Extension(path)) {
        TagLib::MPEG::File mpegFile(path.c_str(), false);
        if (!mpegFile.isValid() || mpegFile.tag() == nullptr) {
            return result;
        }
        const TagLib::Tag* tag = mpegFile.tag();
        const TagLib::PropertyMap props = mpegFile.properties();
        const std::array<std::string, 10> fields = {
            tag->title().to8Bit(true),
            tag->artist().to8Bit(true),
            tag->album().to8Bit(true),
            firstProperty(props, "ALBUMARTIST"),
            tag->year() > 0 ? std::to_string(tag->year()) : "",
            tag->genre().to8Bit(true),
            tag->track() > 0 ? std::to_string(tag->track()) : "",
            firstProperty(props, "DISCNUMBER"),
            tag->comment().to8Bit(true),
            readLyricsFromFile(path, props),
        };
        for (jsize i = 0; i < 10; ++i) {
            env->SetObjectArrayElement(result, i, env->NewStringUTF(fields[static_cast<std::size_t>(i)].c_str()));
        }
        return result;
    }

    TagLib::FileRef ref(path.c_str(), false);
    if (ref.isNull() || ref.tag() == nullptr || ref.file() == nullptr) {
        return result;
    }

    const TagLib::Tag* tag = ref.tag();
    const TagLib::PropertyMap props = ref.file()->properties();

    const std::array<std::string, 10> fields = {
        tag->title().to8Bit(true),
        tag->artist().to8Bit(true),
        tag->album().to8Bit(true),
        firstProperty(props, "ALBUMARTIST"),
        tag->year() > 0 ? std::to_string(tag->year()) : "",
        tag->genre().to8Bit(true),
        tag->track() > 0 ? std::to_string(tag->track()) : "",
        firstProperty(props, "DISCNUMBER"),
        tag->comment().to8Bit(true),
        readLyricsFromFile(path, props),
    };
    for (jsize i = 0; i < 10; ++i) {
        env->SetObjectArrayElement(result, i, env->NewStringUTF(fields[static_cast<std::size_t>(i)].c_str()));
    }
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeReadArtwork(
    JNIEnv* env,
    jobject /* thiz */,
    jstring filePath
) {
    const std::string path = jstringToUtf8(env, filePath);
    if (path.empty()) return env->NewByteArray(0);
    const TagLib::ByteVector art = extractEmbeddedArtwork(path);
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(art.size()));
    if (arr != nullptr && !art.isEmpty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(art.size()), reinterpret_cast<const jbyte*>(art.data()));
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeWriteTagsAtomic(
    JNIEnv* env,
    jobject /* thiz */,
    jstring filePath,
    jstring title,
    jstring artist,
    jstring album,
    jstring albumArtist,
    jint year,
    jstring genre,
    jint trackNumber,
    jint discNumber,
    jstring comment,
    jstring lyrics,
    jbyteArray artworkBytes,
    jboolean removeArtwork
) {
    setLastError("");
    const std::string targetPath = jstringToUtf8(env, filePath);
    if (targetPath.empty()) {
        setLastError("empty file path");
        return JNI_FALSE;
    }

    const std::string tmpPath = buildTmpPathSameExtension(targetPath);
    if (!copyFileBytes(targetPath, tmpPath)) {
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }

    const std::string sTitle = jstringToUtf8(env, title);
    const std::string sArtist = jstringToUtf8(env, artist);
    const std::string sAlbum = jstringToUtf8(env, album);
    const std::string sAlbumArtist = jstringToUtf8(env, albumArtist);
    const std::string sGenre = jstringToUtf8(env, genre);
    const std::string sComment = jstringToUtf8(env, comment);
    const std::string sLyrics = jstringToUtf8(env, lyrics);

    TagLib::ByteVector artVec;
    if (artworkBytes != nullptr) {
        const jsize len = env->GetArrayLength(artworkBytes);
        if (len > 0) {
            std::vector<char> buf(static_cast<std::size_t>(len));
            env->GetByteArrayRegion(artworkBytes, 0, len, reinterpret_cast<jbyte*>(buf.data()));
            artVec.setData(buf.data(), static_cast<unsigned int>(len));
        }
    }

    const bool mp3Mode = isMp3Extension(tmpPath);
    bool saved = false;
    if (mp3Mode) {
        saved = writeMp3AtomicTags(
            tmpPath,
            sTitle,
            sArtist,
            sAlbum,
            sAlbumArtist,
            year,
            sGenre,
            trackNumber,
            discNumber,
            sComment,
            sLyrics,
            artVec,
            removeArtwork == JNI_TRUE
        );
    } else {
        {
            TagLib::FileRef ref(tmpPath.c_str(), false);
            if (ref.isNull() || ref.file() == nullptr) {
                setLastError("invalid container or unsupported format for extension");
                std::remove(tmpPath.c_str());
                return JNI_FALSE;
            }
            if (ref.file()->readOnly()) {
                setLastError("file not readable/writable");
                std::remove(tmpPath.c_str());
                return JNI_FALSE;
            }
            if (ref.tag() == nullptr) {
                setLastError("no tag structure found in container");
                std::remove(tmpPath.c_str());
                return JNI_FALSE;
            }

            TagLib::Tag* tag = ref.tag();
            tag->setTitle(TagLib::String(sTitle, TagLib::String::UTF8));
            tag->setArtist(TagLib::String(sArtist, TagLib::String::UTF8));
            tag->setAlbum(TagLib::String(sAlbum, TagLib::String::UTF8));
            tag->setGenre(TagLib::String(sGenre, TagLib::String::UTF8));
            tag->setComment(TagLib::String(sComment, TagLib::String::UTF8));
            tag->setYear(year > 0 ? static_cast<unsigned int>(year) : 0);
            tag->setTrack(trackNumber > 0 ? static_cast<unsigned int>(trackNumber) : 0);

            TagLib::PropertyMap props = ref.file()->properties();
            setOrEraseProperty(props, "ALBUMARTIST", sAlbumArtist);
            setOrEraseProperty(props, "DISCNUMBER", discNumber > 0 ? std::to_string(discNumber) : "");
            setOrEraseProperty(props, "LYRICS", sLyrics);
            ref.file()->setProperties(props);
            saved = ref.save();
            if (!saved) {
                setLastError("TagLib generic save failed");
            }
        }

        if (saved && !applyArtworkUpdateNonMp3(tmpPath, artVec, removeArtwork == JNI_TRUE)) {
            saved = false;
        }
    }

    if (!saved) {
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }

    // Integrity check: verify file non-empty and re-openable before atomic rename
    std::error_code ec;
    const auto tmpSize = std::filesystem::file_size(tmpPath, ec);
    if (ec || tmpSize == 0) {
        setLastError("post-write file size is zero");
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }
    if (mp3Mode) {
        TagLib::MPEG::File verifyMpeg(tmpPath.c_str(), false);
        if (!verifyMpeg.isValid() || verifyMpeg.ID3v2Tag() == nullptr) {
            setLastError("MP3 verification failed after save");
            std::remove(tmpPath.c_str());
            return JNI_FALSE;
        }
    } else {
        TagLib::FileRef verifyRef(tmpPath.c_str(), false);
        if (verifyRef.isNull() || verifyRef.tag() == nullptr) {
            setLastError("container verification failed after save");
            std::remove(tmpPath.c_str());
            return JNI_FALSE;
        }
    }

    if (std::rename(tmpPath.c_str(), targetPath.c_str()) != 0) {
        setLastError(std::string("atomic rename failed: ") + std::strerror(errno));
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }

    return JNI_TRUE;
}

} // extern "C"
