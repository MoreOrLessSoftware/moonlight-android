#pragma once

#include <cstdint>
#include <cstdio>
#include <map>
#include <string>

namespace vkr {

// Writes the frame timing format that moonlight-common-c's docs/frame-timing.md describes: one row
// per frame, with when it arrived from the network, was decoded, reached the pacer and reached the
// screen. A host that traces sessions joins it with its own trace of the same frames.
//
// It's fed the same events as PacerTrace's event lines (named after them here), and works out each
// frame's row from them, so it can be run over a recorded events trace as well
// (tests/pacer_replay.cpp --frames). Times in are nanoseconds on our clock (CLOCK_MONOTONIC), except
// for the N line's receive and enqueue times and the capture time, which are on moonlight-common-c's;
// the rows are all on moonlight-common-c's clock, in microseconds, as the format asks.
//
// A frame's row is written once it's been on screen (its present's actual time came, P), or a
// second after it was first seen, with whatever is known by then: without display timing there's
// no P, and a frame the pacer skipped is never shown.
class FrameTimingWriter {
public:
    ~FrameTimingWriter() { close(); }

    // Starts writing to path, with the session trace's ID in the header (if not empty)
    bool open(const std::string& path, const std::string& sessionTraceId);
    // Writes the frames still waiting, then closes the file
    void close();
    bool isOpen() const { return file_ != nullptr; }

    // N: the frame's network timing. receiveNs and enqueueNs are on moonlight-common-c's clock,
    // queuedNs on ours, and commonToLocalNs our clock less moonlight-common-c's. captureUs is when
    // the host captured it on moonlight-common-c's clock, 0 if unknown.
    void received(int64_t hostPtsNs, int64_t receiveNs, int64_t enqueueNs, int64_t queuedNs, int64_t commonToLocalNs,
                  int64_t captureUs);
    // M: a MediaCodec frame taken from the image reader, its decode done at signaledNs (0 if
    // unknown) or at the latest by acquiredNs
    void imageAcquired(int64_t hostPtsNs, int64_t acquiredNs, int64_t signaledNs);
    // D: a PyroWave frame decoded, done at doneNs
    void decoded(int64_t hostPtsNs, int64_t doneNs);
    // K: a partial PyroWave frame: 1 lost packets, 2 cut short at its deadline
    void partial(int64_t hostPtsNs, int kind);
    // F: the frame arrived at the pacer
    void arrived(int64_t hostPtsNs, int64_t arrivalNs);
    // V, A or I: the frame went to the screen in present presentId (0 if presents aren't
    // identified), at nowNs. For I, targetNs is the scan a front buffer drew it for (0 otherwise).
    void shown(int64_t hostPtsNs, uint64_t presentId, int64_t nowNs, int64_t targetNs = 0);
    // Q: present presentId was handed to the compositor at queuedNs
    void queued(uint64_t presentId, int64_t queuedNs);
    // P: present presentId reached the screen at actualNs
    void presented(uint64_t presentId, int64_t actualNs);
    // A comment line, such as the host's clock rate
    void comment(const std::string& text);

private:
    struct Frame {
        int64_t firstSeenNs = 0;   // Our clock, for giving up on it
        int64_t receiveNs = 0;     // moonlight-common-c's clock, from here down
        int64_t enqueueNs = 0;
        int64_t captureUs = 0;
        int64_t decodedNs = 0;     // Our clock, from here down
        int64_t arrivalNs = 0;
        int64_t shownNs = 0;
        int64_t queuedNs = 0;
        int64_t actualNs = 0;
        uint64_t presentId = 0;
        int partial = 0;
    };

    Frame& frame(int64_t hostPtsNs, int64_t nowNs);
    // Writes the frames seen more than a second before nowNs
    void expire(int64_t nowNs);
    void writeRow(int64_t hostPtsNs, const Frame& frame);
    int64_t toCommonUs(int64_t localNs) const;

    FILE* file_ = nullptr;
    std::map<int64_t, Frame> frames_;          // By host timestamp
    std::map<uint64_t, int64_t> presents_;     // Present ID to the frame it showed
    int64_t commonToLocalNs_ = 0;
    bool haveCommonToLocal_ = false;
    int64_t rows_ = 0;
};

}  // namespace vkr
