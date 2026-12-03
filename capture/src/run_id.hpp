#pragma once
#include <string>

namespace capture {

// Returns the capture time as ISO-8601 UTC to the second, e.g. 2026-11-29T10:15:32Z.
std::string isoTimestampUtc();

// Builds a run ID per capture-format.md: yyyyMMddTHHmmssZ-<shortRand>,
// e.g. 20261129T101532Z-a1b2.
std::string makeRunId();

// The S3 key rule shared with the Java side: captures/<runId>.ply.
std::string keyForRunId(const std::string& runId);

} // namespace capture
