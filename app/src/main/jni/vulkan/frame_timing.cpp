#include "frame_timing.h"

namespace vkr {

namespace {
    // How long a frame waits for its present's actual time before its row is written without it
    constexpr int64_t kHoldNs = 1'000'000'000;
    // How often waiting frames are checked
    constexpr int64_t kExpireIntervalNs = 100'000'000;
    // Frames kept waiting at most, should times stop making sense
    constexpr size_t kMaxFrames = 2048;
    // About 10 hours at 144 Hz
    constexpr int64_t kMaxRows = 5'000'000;
}

bool FrameTimingWriter::open(const std::string& path, const std::string& sessionTraceId) {
    close();
    file_ = fopen(path.c_str(), "w");
    if (!file_) {
        return false;
    }
    setvbuf(file_, nullptr, _IOFBF, 1 << 16);
    fprintf(file_, "# moonlight frame timing v1\n");
    if (!sessionTraceId.empty()) {
        fprintf(file_, "# session trace %s\n", sessionTraceId.c_str());
    }
    fprintf(file_, "# moonlight-android Vulkan renderer. decoded_us: MediaCodec's fence for the frame signalled (or\n"
                   "#   it was taken from the decoder, where that's unknown); for PyroWave, its decode finished on the\n"
                   "#   GPU. present_us: when it reached the screen by display timing, otherwise when it was handed\n"
                   "#   to the compositor, or for a front buffer the scan it was drawn for.\n");
    fprintf(file_, "frame,host_us,capture_local_us,first_packet_us,last_packet_us,decoded_us,arrival_us,present_us,"
                   "partial,present_id\n");
    return true;
}

void FrameTimingWriter::close() {
    if (!file_) {
        return;
    }
    for (const auto& [hostPtsNs, frame] : frames_) {
        writeRow(hostPtsNs, frame);
    }
    frames_.clear();
    presents_.clear();
    fclose(file_);
    file_ = nullptr;
}

void FrameTimingWriter::comment(const std::string& text) {
    if (file_) {
        fprintf(file_, "# %s\n", text.c_str());
    }
}

FrameTimingWriter::Frame& FrameTimingWriter::frame(int64_t hostPtsNs, int64_t nowNs) {
    Frame& frame = frames_[hostPtsNs];
    if (frame.firstSeenNs == 0) {
        frame.firstSeenNs = nowNs;
    }
    return frame;
}

void FrameTimingWriter::received(int64_t hostPtsNs, int64_t receiveNs, int64_t enqueueNs, int64_t queuedNs,
                                 int64_t commonToLocalNs, int64_t captureUs) {
    if (!file_) {
        return;
    }
    commonToLocalNs_ = commonToLocalNs;
    haveCommonToLocal_ = true;
    Frame& f = frame(hostPtsNs, queuedNs);
    f.receiveNs = receiveNs;
    f.enqueueNs = enqueueNs;
    f.captureUs = captureUs;
}

void FrameTimingWriter::imageAcquired(int64_t hostPtsNs, int64_t acquiredNs, int64_t signaledNs) {
    if (!file_) {
        return;
    }
    frame(hostPtsNs, acquiredNs).decodedNs = signaledNs > 0 ? signaledNs : acquiredNs;
}

void FrameTimingWriter::decoded(int64_t hostPtsNs, int64_t doneNs) {
    if (!file_) {
        return;
    }
    frame(hostPtsNs, doneNs).decodedNs = doneNs;
}

void FrameTimingWriter::partial(int64_t hostPtsNs, int kind) {
    if (!file_) {
        return;
    }
    // It can come before anything else of the frame, so its time is set by what comes next
    frames_[hostPtsNs].partial = kind;
}

void FrameTimingWriter::arrived(int64_t hostPtsNs, int64_t arrivalNs) {
    if (!file_) {
        return;
    }
    frame(hostPtsNs, arrivalNs).arrivalNs = arrivalNs;
    expire(arrivalNs);
}

void FrameTimingWriter::shown(int64_t hostPtsNs, uint64_t presentId, int64_t nowNs, int64_t targetNs) {
    if (!file_) {
        return;
    }
    auto it = frames_.find(hostPtsNs);
    if (it != frames_.end() && it->second.shownNs == 0) {
        it->second.shownNs = targetNs > 0 ? targetNs : nowNs;
        it->second.presentId = presentId;
        if (presentId != 0) {
            presents_[presentId] = hostPtsNs;
        }
    }
    expire(nowNs);
}

void FrameTimingWriter::queued(uint64_t presentId, int64_t queuedNs) {
    if (!file_ || presentId == 0) {
        return;
    }
    auto present = presents_.find(presentId);
    if (present == presents_.end()) {
        return;
    }
    auto it = frames_.find(present->second);
    if (it != frames_.end()) {
        it->second.queuedNs = queuedNs;
    }
}

void FrameTimingWriter::presented(uint64_t presentId, int64_t actualNs) {
    if (!file_) {
        return;
    }
    auto present = presents_.find(presentId);
    if (present == presents_.end()) {
        return;
    }
    auto it = frames_.find(present->second);
    presents_.erase(present);
    if (it != frames_.end()) {
        it->second.actualNs = actualNs;
        writeRow(it->first, it->second);
        frames_.erase(it);
    }
}

void FrameTimingWriter::expire(int64_t nowNs) {
    static_assert(kExpireIntervalNs < kHoldNs, "frames are checked more often than they're held");
    if (frames_.size() <= kMaxFrames) {
        bool any = false;
        for (const auto& entry : frames_) {
            if (entry.second.firstSeenNs != 0 && nowNs - entry.second.firstSeenNs > kHoldNs) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }
    }
    for (auto it = frames_.begin(); it != frames_.end();) {
        if ((it->second.firstSeenNs != 0 && nowNs - it->second.firstSeenNs > kHoldNs) || frames_.size() > kMaxFrames) {
            writeRow(it->first, it->second);
            if (it->second.presentId != 0) {
                presents_.erase(it->second.presentId);
            }
            it = frames_.erase(it);
        }
        else {
            ++it;
        }
    }
}

int64_t FrameTimingWriter::toCommonUs(int64_t localNs) const {
    if (localNs <= 0 || !haveCommonToLocal_) {
        return 0;
    }
    return (localNs - commonToLocalNs_) / 1000;
}

void FrameTimingWriter::writeRow(int64_t hostPtsNs, const Frame& f) {
    if (!file_ || rows_ >= kMaxRows) {
        return;
    }
    const int64_t presentNs = f.actualNs > 0 ? f.actualNs : f.queuedNs > 0 ? f.queuedNs : f.shownNs;
    rows_++;
    fprintf(file_, "%lld,%lld,%lld,%lld,%lld,%lld,%lld,%lld,%d,%llu\n", static_cast<long long>(rows_),
            static_cast<long long>(hostPtsNs / 1000), static_cast<long long>(f.captureUs),
            static_cast<long long>(f.receiveNs / 1000), static_cast<long long>(f.enqueueNs / 1000),
            static_cast<long long>(toCommonUs(f.decodedNs)), static_cast<long long>(toCommonUs(f.arrivalNs)),
            static_cast<long long>(toCommonUs(presentNs)), f.partial,
            static_cast<unsigned long long>(f.presentId));
}

}  // namespace vkr
