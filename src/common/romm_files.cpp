// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

#include <atomic>
#include <mutex>
#include <utility>
#include "common/romm_files.h"

namespace Common::RomM {

namespace {

constexpr std::string_view Prefix = "romm://";

struct Registry {
    std::mutex mutex;
    Opener opener;
    SizeLookup size_lookup;
    std::vector<std::string> add_ons;
};

// Constructed on first use, so a source set from another file's static initializer is kept.
Registry& GetRegistry() {
    static Registry registry;
    return registry;
}

std::atomic<FrameListener> frame_listener{nullptr};

} // namespace

bool IsStreamed(std::string_view path) {
    return path.starts_with(Prefix);
}

void SetSource(Opener opener, SizeLookup size_lookup) {
    auto& registry = GetRegistry();
    std::scoped_lock lock{registry.mutex};
    registry.opener = std::move(opener);
    registry.size_lookup = std::move(size_lookup);
}

std::unique_ptr<File> Open(const std::string& path) {
    Opener opener;
    {
        auto& registry = GetRegistry();
        std::scoped_lock lock{registry.mutex};
        opener = registry.opener;
    }
    // Opening can wait for the network, so it runs without the lock.
    return opener ? opener(path) : nullptr;
}

std::optional<u64> GetSize(const std::string& path) {
    SizeLookup size_lookup;
    {
        auto& registry = GetRegistry();
        std::scoped_lock lock{registry.mutex};
        size_lookup = registry.size_lookup;
    }
    return size_lookup ? size_lookup(path) : std::nullopt;
}

void SetAddOns(std::vector<std::string> paths) {
    auto& registry = GetRegistry();
    std::scoped_lock lock{registry.mutex};
    registry.add_ons = std::move(paths);
}

std::vector<std::string> GetAddOns() {
    auto& registry = GetRegistry();
    std::scoped_lock lock{registry.mutex};
    return registry.add_ons;
}

void SetFrameListener(FrameListener listener) {
    frame_listener.store(listener);
}

void FrameShown() {
    if (const auto listener = frame_listener.load(std::memory_order_relaxed)) {
        listener();
    }
}

} // namespace Common::RomM
