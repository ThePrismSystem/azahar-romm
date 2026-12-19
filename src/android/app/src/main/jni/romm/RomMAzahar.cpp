// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

// RomM: hooks the RomM kit's streaming into Azahar when the native library loads. The kit's own
// JNI (RomMJni.cpp) creates the engine; files are read through it once it exists.

#include <memory>
#include <string>
#include <vector>

#include <jni.h>

#include "RomMEngine.h"
#include "common/logging/log.h"
#include "common/romm_files.h"
#include "core/file_sys/ncch_container.h"
#include "core/loader/loader.h"
#include "jni/android_common/android_common.h"

namespace {

class StreamedFile final : public Common::RomM::File {
public:
    explicit StreamedFile(std::unique_ptr<RomM::OpenFile> file_) : file(std::move(file_)) {}

    u64 GetSize() const override {
        return file->Size();
    }

    std::size_t ReadAt(u64 offset, void* data, std::size_t length) override {
        return file->Read(offset, static_cast<u8*>(data), length);
    }

private:
    std::unique_ptr<RomM::OpenFile> file;
};

struct InstallOnLoad {
    InstallOnLoad() {
        Common::RomM::SetSource(
            [](const std::string& path) -> std::unique_ptr<Common::RomM::File> {
                auto file = RomM::OpenFile::Open(path);
                return file ? std::make_unique<StreamedFile>(std::move(file)) : nullptr;
            },
            [](const std::string& path) -> std::optional<u64> { return RomM::KnownSize(path); });
        Common::RomM::SetFrameListener(RomM::FrameShown);
    }
} install_on_load;

/// Reads a program's headers and code, which is what loading it needs before it runs.
void ReadProgram(const std::string& path) {
    FileSys::NCCHContainer container(path);
    std::vector<u8> code;
    const auto result = container.LoadSectionExeFS(".code", code);
    LOG_INFO(Frontend, "Read {}: result {}, {} bytes of code", path, result, code.size());
}

} // namespace

extern "C" {

void Java_org_citra_citra_1emu_romm_AzaharRomMNative_prepare(JNIEnv* env, jobject, jstring j_path,
                                                             jobjectArray j_add_ons) {
    std::vector<std::string> add_ons;
    for (jsize i = 0; i < env->GetArrayLength(j_add_ons); i++) {
        auto* const add_on = static_cast<jstring>(env->GetObjectArrayElement(j_add_ons, i));
        add_ons.push_back(GetJString(env, add_on));
        env->DeleteLocalRef(add_on);
    }
    Common::RomM::SetAddOns(add_ons);

    const std::string path = GetJString(env, j_path);
    if (Common::RomM::IsStreamed(path)) {
        ReadProgram(path);
    }
    for (const std::string& add_on : add_ons) {
        ReadProgram(add_on);
    }
}

} // extern "C"
