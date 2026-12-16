#include <jni.h>
#include <array>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

#include <taglib/aifffile.h>
#include <taglib/apefile.h>
#include <taglib/apetag.h>
#include <taglib/attachedpictureframe.h>
#include <taglib/fileref.h>
#include <taglib/flacfile.h>
#include <taglib/flacpicture.h>
#include <taglib/id3v2tag.h>
#include <taglib/mp4coverart.h>
#include <taglib/mp4file.h>
#include <taglib/mp4item.h>
#include <taglib/mp4tag.h>
#include <taglib/mpegfile.h>
#include <taglib/opusfile.h>
#include <taglib/tbytevector.h>
#include <taglib/tpropertymap.h>
#include <taglib/tstring.h>
#include <taglib/unsynchronizedlyricsframe.h>
#include <taglib/vorbisfile.h>
#include <taglib/wavfile.h>
#include <taglib/wavpackfile.h>
#include <taglib/xiphcomment.h>

namespace {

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

bool applyArtworkUpdate(
    const std::string& path,
    const TagLib::ByteVector& artworkBytes,
    bool removeArtwork
) {
    if (!removeArtwork && artworkBytes.isEmpty()) {
        return true;
    }

    const bool isPng = artworkBytes.size() >= 4 &&
        static_cast<unsigned char>(artworkBytes[0]) == 0x89 &&
        artworkBytes[1] == 'P' &&
        artworkBytes[2] == 'N' &&
        artworkBytes[3] == 'G';
    const char* mime = isPng ? "image/png" : "image/jpeg";

    // MPEG (MP3)
    {
        TagLib::MPEG::File file(path.c_str(), false);
        if (file.isValid()) {
            auto* tag = file.ID3v2Tag(true);
            if (tag != nullptr) {
                tag->removeFrames("APIC");
                if (!removeArtwork) {
                    auto* frame = new TagLib::ID3v2::AttachedPictureFrame();
                    frame->setMimeType(mime);
                    frame->setType(TagLib::ID3v2::AttachedPictureFrame::FrontCover);
                    frame->setPicture(artworkBytes);
                    tag->addFrame(frame);
                }
                return file.save();
            }
        }
    }

    // FLAC
    {
        TagLib::FLAC::File file(path.c_str(), false);
        if (file.isValid()) {
            file.removePictures();
            if (!removeArtwork) {
                auto* pic = new TagLib::FLAC::Picture();
                pic->setType(TagLib::FLAC::Picture::FrontCover);
                pic->setMimeType(mime);
                pic->setData(artworkBytes);
                file.addPicture(pic);
            }
            return file.save();
        }
    }

    // MP4 / M4A / ALAC
    {
        TagLib::MP4::File file(path.c_str(), false);
        if (file.isValid() && file.tag() != nullptr) {
            auto* tag = file.tag();
            tag->removeItem("covr");
            if (!removeArtwork) {
                const auto fmt = isPng ? TagLib::MP4::CoverArt::PNG : TagLib::MP4::CoverArt::JPEG;
                TagLib::MP4::CoverArtList artList;
                artList.append(TagLib::MP4::CoverArt(fmt, artworkBytes));
                tag->setItem("covr", TagLib::MP4::Item(artList));
            }
            return file.save();
        }
    }

    // Ogg Opus
    {
        TagLib::Ogg::Opus::File file(path.c_str(), false);
        if (file.isValid() && file.tag() != nullptr) {
            auto* xiph = file.tag();
            xiph->removeAllPictures();
            if (!removeArtwork) {
                auto* pic = new TagLib::FLAC::Picture();
                pic->setType(TagLib::FLAC::Picture::FrontCover);
                pic->setMimeType(mime);
                pic->setData(artworkBytes);
                xiph->addPicture(pic);
            }
            return file.save();
        }
    }

    // Ogg Vorbis
    {
        TagLib::Ogg::Vorbis::File file(path.c_str(), false);
        if (file.isValid() && file.tag() != nullptr) {
            auto* xiph = file.tag();
            xiph->removeAllPictures();
            if (!removeArtwork) {
                auto* pic = new TagLib::FLAC::Picture();
                pic->setType(TagLib::FLAC::Picture::FrontCover);
                pic->setMimeType(mime);
                pic->setData(artworkBytes);
                xiph->addPicture(pic);
            }
            return file.save();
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

void writeLyricsToFile(const std::string& path, const std::string& lyrics) {
    TagLib::MPEG::File mpegFile(path.c_str(), false);
    if (mpegFile.isValid() && mpegFile.ID3v2Tag() != nullptr) {
        auto* tag = mpegFile.ID3v2Tag(true);
        tag->removeFrames("USLT");
        if (!lyrics.empty()) {
            auto* frame = new TagLib::ID3v2::UnsynchronizedLyricsFrame(TagLib::String::UTF8);
            frame->setText(TagLib::String(lyrics, TagLib::String::UTF8));
            tag->addFrame(frame);
        }
        mpegFile.save();
    }
}

bool copyFileBytes(const std::string& src, const std::string& dst) {
    std::ifstream in(src, std::ios::binary);
    if (!in.is_open()) return false;
    std::ofstream out(dst, std::ios::binary | std::ios::trunc);
    if (!out.is_open()) return false;
    out << in.rdbuf();
    out.flush();
    return in.good() && out.good();
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeGetBackendInfo(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string info = "TagLib 1.13.1 C++20 (ID3v2 / Vorbis / MP4 / APE)";
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_haudio_core_tags_NativeTagBridge_nativeHasTagSupport(
    JNIEnv* env,
    jobject /* thiz */,
    jstring filePath
) {
    const std::string path = jstringToUtf8(env, filePath);
    if (path.empty()) return JNI_FALSE;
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

    TagLib::FileRef ref(path.c_str(), false);
    if (ref.isNull() || ref.tag() == nullptr || ref.file() == nullptr) {
        return result;
    }

    const TagLib::Tag* tag = ref.tag();
    const TagLib::PropertyMap props = ref.file()->properties();

    const std::string title = tag->title().to8Bit(true);
    const std::string artist = tag->artist().to8Bit(true);
    const std::string album = tag->album().to8Bit(true);
    const std::string albumArtist = firstProperty(props, "ALBUMARTIST");
    const std::string year = tag->year() > 0 ? std::to_string(tag->year()) : "";
    const std::string genre = tag->genre().to8Bit(true);
    const std::string trackNum = tag->track() > 0 ? std::to_string(tag->track()) : "";
    const std::string discNum = firstProperty(props, "DISCNUMBER");
    const std::string comment = tag->comment().to8Bit(true);
    const std::string lyrics = readLyricsFromFile(path, props);

    const std::array<std::string, 10> fields = {
        title, artist, album, albumArtist, year, genre, trackNum, discNum, comment, lyrics,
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
    const std::string targetPath = jstringToUtf8(env, filePath);
    if (targetPath.empty()) return JNI_FALSE;

    const std::string tmpPath = targetPath + ".haudio_tmp";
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

    bool saved = false;
    {
        TagLib::FileRef ref(tmpPath.c_str(), false);
        if (!ref.isNull() && ref.tag() != nullptr && ref.file() != nullptr) {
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
        }
    }

    if (!saved) {
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }

    writeLyricsToFile(tmpPath, sLyrics);

    TagLib::ByteVector artVec;
    if (artworkBytes != nullptr) {
        const jsize len = env->GetArrayLength(artworkBytes);
        if (len > 0) {
            std::vector<char> buf(static_cast<std::size_t>(len));
            env->GetByteArrayRegion(artworkBytes, 0, len, reinterpret_cast<jbyte*>(buf.data()));
            artVec.setData(buf.data(), static_cast<unsigned int>(len));
        }
    }

    if (!applyArtworkUpdate(tmpPath, artVec, removeArtwork == JNI_TRUE)) {
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }

    // Integrity check: verify file non-empty and re-openable by TagLib before atomic rename
    std::error_code ec;
    const auto tmpSize = std::filesystem::file_size(tmpPath, ec);
    if (ec || tmpSize == 0) {
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }
    {
        TagLib::FileRef verifyRef(tmpPath.c_str(), false);
        if (verifyRef.isNull() || verifyRef.tag() == nullptr) {
            std::remove(tmpPath.c_str());
            return JNI_FALSE;
        }
    }

    if (std::rename(tmpPath.c_str(), targetPath.c_str()) != 0) {
        std::remove(tmpPath.c_str());
        return JNI_FALSE;
    }

    return JNI_TRUE;
}

} // extern "C"
