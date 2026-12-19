// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

// RomM: games streamed from a RomM server have paths of the form "romm://<file id>/<file name>".
// The frontend that owns the streaming engine registers a source for them. Without one, such paths
// don't exist.

#pragma once

#include <cstddef>
#include <functional>
#include <memory>
#include <optional>
#include <string>
#include <string_view>
#include <vector>
#include "common/common_types.h"

namespace Common::RomM {

/// A streamed file opened for reading. Can be read from several threads at once.
class File {
public:
    virtual ~File() = default;
    virtual u64 GetSize() const = 0;
    /// Reads up to `length` bytes, fewer at the end of the file or after an error.
    virtual std::size_t ReadAt(u64 offset, void* data, std::size_t length) = 0;
};

using Opener = std::function<std::unique_ptr<File>(const std::string& path)>;
using SizeLookup = std::function<std::optional<u64>(const std::string& path)>;

bool IsStreamed(std::string_view path);

void SetSource(Opener opener, SizeLookup size_lookup);

/// The file at a streamed path, or nullptr if it can't be opened.
std::unique_ptr<File> Open(const std::string& path);

/// The size of the file at a streamed path, or nullopt if there is no such file.
std::optional<u64> GetSize(const std::string& path);

/// The CIA files with updates and DLC for the game that is about to boot.
void SetAddOns(std::vector<std::string> paths);
std::vector<std::string> GetAddOns();

/// Calls `listener` after each frame of the game, for noting slow frames while streaming.
using FrameListener = void (*)();
void SetFrameListener(FrameListener listener);
void FrameShown();

} // namespace Common::RomM
