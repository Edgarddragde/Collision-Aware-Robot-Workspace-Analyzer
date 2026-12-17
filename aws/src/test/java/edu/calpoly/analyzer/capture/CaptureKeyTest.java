package edu.calpoly.analyzer.capture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Tests the mapping between capture run IDs and S3 object keys. */
class CaptureKeyTest {

    @Test
    void keyFollowsSharedRule() {
        assertEquals("captures/20261129T101532Z-a1b2.ply",
                CaptureKey.forRunId("20261129T101532Z-a1b2"));
    }

    @Test
    void runIdRoundTripsThroughKey() {
        String runId = "20261129T101532Z-a1b2";
        assertEquals(runId, CaptureKey.runIdFromKey(CaptureKey.forRunId(runId)));
    }

    @Test
    void rejectsBlankOrSlashRunId() {
        assertThrows(IllegalArgumentException.class, () -> CaptureKey.forRunId(""));
        assertThrows(IllegalArgumentException.class, () -> CaptureKey.forRunId("a/b"));
    }

    @Test
    void nonCaptureKeysReturnNullRunId() {
        assertNull(CaptureKey.runIdFromKey("other/thing.txt"));
        assertNull(CaptureKey.runIdFromKey("captures/thing.txt"));
        assertNull(CaptureKey.runIdFromKey(null));
    }
}
