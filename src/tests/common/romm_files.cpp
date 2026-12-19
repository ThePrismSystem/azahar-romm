// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

#include <algorithm>
#include <array>
#include <cstring>
#include <map>
#include <memory>
#include <optional>
#include <string>
#include <vector>

#include <catch2/catch_test_macros.hpp>

#include "common/alignment.h"
#include "common/file_util.h"
#include "common/romm_files.h"
#include "core/file_sys/ncch_container.h"
#include "core/hle/service/am/am.h"
#include "core/hle/service/fs/archive.h"
#include "core/loader/loader.h"

namespace {

using Files = std::map<std::string, std::vector<u8>>;

class MemoryFile final : public Common::RomM::File {
public:
    explicit MemoryFile(const std::vector<u8>& data_) : data(data_) {}

    u64 GetSize() const override {
        return data.size();
    }

    std::size_t ReadAt(u64 offset, void* out, std::size_t length) override {
        if (offset >= data.size()) {
            return 0;
        }
        length = std::min<std::size_t>(length, data.size() - offset);
        std::memcpy(out, data.data() + offset, length);
        return length;
    }

private:
    const std::vector<u8>& data;
};

/// Serves files from memory under romm:// paths while it exists.
class Server {
public:
    explicit Server(Files files_) : files(std::move(files_)) {
        Common::RomM::SetSource(
            [this](const std::string& path) -> std::unique_ptr<Common::RomM::File> {
                const auto it = files.find(path);
                return it == files.end() ? nullptr : std::make_unique<MemoryFile>(it->second);
            },
            [this](const std::string& path) -> std::optional<u64> {
                const auto it = files.find(path);
                return it == files.end() ? std::nullopt : std::make_optional(it->second.size());
            });
    }
    ~Server() {
        Common::RomM::SetSource({}, {});
    }

private:
    Files files;
};

void Put32BE(std::vector<u8>& data, std::size_t offset, u32 value) {
    for (int i = 0; i < 4; i++) {
        data[offset + i] = static_cast<u8>(value >> (24 - 8 * i));
    }
}

void Put32LE(std::vector<u8>& data, std::size_t offset, u32 value) {
    for (int i = 0; i < 4; i++) {
        data[offset + i] = static_cast<u8>(value >> (8 * i));
    }
}

constexpr std::size_t ContentSize = 0x400;

/// A CIA with one content that starts like an NCCH.
std::vector<u8> MakeCia(u64 title_id, bool encrypted = false) {
    constexpr std::size_t header_size = 0x2020;
    constexpr std::size_t ticket_size = 0x350;
    constexpr std::size_t tmd_body = 0x140;
    constexpr std::size_t tmd_size = tmd_body + 0xC4 + 64 * 0x24 + 0x30;
    const std::size_t ticket = Common::AlignUp<std::size_t>(header_size, 64);
    const std::size_t tmd = Common::AlignUp<std::size_t>(ticket + ticket_size, 64);
    const std::size_t content = Common::AlignUp<std::size_t>(tmd + tmd_size, 64);

    std::vector<u8> data(content + ContentSize);
    Put32LE(data, 0x00, header_size);
    Put32LE(data, 0x0C, ticket_size);
    Put32LE(data, 0x10, tmd_size);
    Put32LE(data, 0x18, ContentSize);
    data[0x20] = 0x80; // content 0 is present

    Put32BE(data, ticket, 0x10004); // RSA-2048 with SHA-256
    Put32BE(data, tmd, 0x10004);
    Put32BE(data, tmd + tmd_body + 0x4C, static_cast<u32>(title_id >> 32));
    Put32BE(data, tmd + tmd_body + 0x50, static_cast<u32>(title_id));
    data[tmd + tmd_body + 0x9F] = 1; // one content
    const std::size_t chunk = tmd + tmd_body + 0xC4 + 64 * 0x24;
    data[chunk + 7] = encrypted ? 1 : 0;
    Put32BE(data, chunk + 12, ContentSize);

    std::memcpy(data.data() + content + 0x100, "NCCH", 4);
    return data;
}

} // namespace

TEST_CASE("Streamed files are read like files on the device", "[common][romm]") {
    std::vector<u8> data(1000);
    for (std::size_t i = 0; i < data.size(); i++) {
        data[i] = static_cast<u8>(i * 7);
    }
    Server server{{{"romm://7/Game.3ds", data}}};

    REQUIRE(FileUtil::Exists("romm://7/Game.3ds"));
    REQUIRE(FileUtil::GetSize("romm://7/Game.3ds") == 1000);
    REQUIRE_FALSE(FileUtil::IsDirectory("romm://7/Game.3ds"));

    FileUtil::IOFile file("romm://7/Game.3ds", "rb");
    REQUIRE(file.IsOpen());
    REQUIRE(file.IsGood());
    REQUIRE(file.GetSize() == 1000);
    REQUIRE(file.Filename() == "romm://7/Game.3ds");

    std::array<u8, 16> buffer{};
    REQUIRE(file.ReadBytes(buffer.data(), 10) == 10);
    REQUIRE(file.Tell() == 10);
    REQUIRE(buffer[9] == data[9]);

    REQUIRE(file.ReadAtBytes(buffer.data(), 16, 500) == 16);
    REQUIRE(buffer[0] == data[500]);
    REQUIRE(file.Tell() == 10);

    REQUIRE(file.Seek(-4, SEEK_END));
    REQUIRE(file.Tell() == 996);
    REQUIRE(file.Seek(2, SEEK_CUR));
    REQUIRE(file.ReadBytes(buffer.data(), 16) == 2);
    REQUIRE(buffer[1] == data[999]);

    std::array<u32, 4> words{};
    file.Clear();
    REQUIRE(file.IsGood());
    REQUIRE(file.Seek(8, SEEK_SET));
    REQUIRE(file.ReadArray(words.data(), words.size()) == 4);
    REQUIRE(std::memcmp(words.data(), data.data() + 8, 16) == 0);
    REQUIRE(file.Tell() == 24);

    auto copy = file.OpenCopy();
    REQUIRE(copy->IsOpen());
    REQUIRE(copy->Tell() == 0);

    FileUtil::IOFile moved = std::move(file);
    REQUIRE(moved.GetSize() == 1000);
    REQUIRE(moved.Tell() == 24);
    REQUIRE(moved.Close());
    REQUIRE_FALSE(moved.IsOpen());
}

TEST_CASE("Streamed files can't be changed", "[common][romm]") {
    Server server{{{"romm://7/Game.3ds", std::vector<u8>(64)}}};
    FileUtil::IOFile file("romm://7/Game.3ds", "rb");
    REQUIRE(file.WriteBytes("x", 1) == 0);
    file.Clear();
    REQUIRE_FALSE(file.Resize(1));
    REQUIRE(file.GetSize() == 64);
}

TEST_CASE("A streamed path that isn't known doesn't exist", "[common][romm]") {
    Server server{{{"romm://7/Game.3ds", std::vector<u8>(64)}}};
    REQUIRE_FALSE(FileUtil::Exists("romm://7/Game.3ds.exheader"));
    REQUIRE_FALSE(FileUtil::IOFile("romm://8/Other.3ds", "rb").IsOpen());
}

TEST_CASE("Without a source no streamed path exists", "[common][romm]") {
    REQUIRE_FALSE(FileUtil::Exists("romm://7/Game.3ds"));
    REQUIRE_FALSE(FileUtil::IOFile("romm://7/Game.3ds", "rb").IsOpen());
}

TEST_CASE("A streamed CIA is opened as its first content", "[core][romm]") {
    Server server{{{"romm://7/Game.cia", MakeCia(0x0004000000123400)}}};
    const auto file = FileSys::NCCHContainer::AutoOpenNCCHNCSD("romm://7/Game.cia");
    REQUIRE(file->IsOpen());
    REQUIRE(file->GetSize() == ContentSize);
    REQUIRE(file->Filename() == "romm://7/Game.cia");
    u32 magic{};
    REQUIRE(file->ReadAtBytes(&magic, sizeof(magic), 0x100) == sizeof(magic));
    REQUIRE(magic == FileUtil::MakeMagic('N', 'C', 'C', 'H'));
}

TEST_CASE("A streamed file that isn't a game is refused", "[core][romm]") {
    Server server{{{"romm://7/Broken.cia", std::vector<u8>(100)},
                   {"romm://8/Locked.cia", MakeCia(0x0004000000123400, true)}}};
    REQUIRE_FALSE(FileSys::NCCHContainer::AutoOpenNCCHNCSD("romm://7/Broken.cia")->IsOpen());
    REQUIRE_FALSE(FileSys::NCCHContainer::AutoOpenNCCHNCSD("romm://8/Locked.cia")->IsOpen());
}

TEST_CASE("A streamed update can be mounted", "[core][romm]") {
    constexpr u64 update = 0x0004000E00123400;
    constexpr auto sdmc = Service::FS::MediaType::SDMC;
    Server server{{{"romm://9/Update.cia", MakeCia(update)},
                   {"romm://10/Same.cia", MakeCia(update)},
                   {"romm://11/Locked.cia", MakeCia(update + 0x100, true)}}};

    Service::AM::BundleCIAHandler handler;
    REQUIRE(handler.RegisterCIA("romm://9/Update.cia"));
    REQUIRE(handler.HasTitle(update, sdmc, 0));
    REQUIRE(handler.HasContent(update, sdmc, 0));
    REQUIRE(handler.OpenContentFile(update, sdmc, 0)->GetSize() == ContentSize);

    REQUIRE_FALSE(handler.RegisterCIA("romm://10/Same.cia"));
    REQUIRE_FALSE(handler.RegisterCIA("romm://11/Locked.cia"));
    REQUIRE_FALSE(handler.RegisterCIA("romm://12/Gone.cia"));
    REQUIRE(handler.List().size() == 1);
}
