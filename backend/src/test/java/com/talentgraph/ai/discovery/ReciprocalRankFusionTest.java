package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.talentgraph.ai.discovery.ReciprocalRankFusion.FusedEntry;
import com.talentgraph.ai.discovery.ReciprocalRankFusion.RrfScore;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReciprocalRankFusionTest {

    private static final UUID LOW_HEX = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID MID_HEX = UUID.fromString("33000000-0000-4000-8000-000000000002");
    private static final UUID HIGH_HEX = UUID.fromString("90000000-0000-4000-8000-000000000001");
    private static final UUID TOP_HEX = UUID.fromString("f0000000-0000-4000-8000-000000000001");

    @Test
    void fusesRankedListsWithExactRrfScoresAndUnsignedUuidTieBreak() {
        // HIGH_HEX: kw=1, sem=2 -> 1/61 + 1/62 = 123/3782
        // LOW_HEX:  kw=2, sem=1 -> 1/62 + 1/61 = 123/3782 (exact tie -> LOW_HEX < HIGH_HEX unsigned!)
        // MID_HEX:  kw=3, sem=3 -> 1/63 + 1/63 = 2/63
        // TOP_HEX:  kw=absent, sem=4 -> 1/64
        var fused = ReciprocalRankFusion.fuse(
            List.of(HIGH_HEX, LOW_HEX, MID_HEX),
            List.of(LOW_HEX, HIGH_HEX, MID_HEX, TOP_HEX),
            100
        );

        assertThat(fused).containsExactly(
            new FusedEntry(LOW_HEX, new RrfScore(123, 3782)),
            new FusedEntry(HIGH_HEX, new RrfScore(123, 3782)),
            new FusedEntry(MID_HEX, new RrfScore(2, 63)),
            new FusedEntry(TOP_HEX, new RrfScore(1, 64))
        );
    }

    @Test
    void reducesEqualEvenRanksToCanonicalFractionAndBreaksSymmetricSingleListTies() {
        // MID_HEX: kw=2, sem=2 -> 2/62 = 1/31 (reduced denominator < 61)
        // HIGH_HEX: kw=1 only -> 1/61
        // LOW_HEX: sem=1 only -> 1/61 (exact tie with HIGH_HEX -> LOW_HEX before HIGH_HEX unsigned)
        var fused = ReciprocalRankFusion.fuse(List.of(HIGH_HEX, MID_HEX), List.of(LOW_HEX, MID_HEX), 100);

        assertThat(fused).containsExactly(
            new FusedEntry(MID_HEX, new RrfScore(1, 31)),
            new FusedEntry(LOW_HEX, new RrfScore(1, 61)),
            new FusedEntry(HIGH_HEX, new RrfScore(1, 61))
        );
        assertThat(RrfScore.parse("1/31")).isEqualTo(new RrfScore(1, 31));
    }

    @Test
    void deduplicatesKeepingFirstOccurrenceAndRenumbersDistinctRanksFromOne() {
        // Duplicates inside a list must NOT shift later distinct items' ranks or double-count score.
        var fused = ReciprocalRankFusion.fuse(
            List.of(LOW_HEX, LOW_HEX, MID_HEX, LOW_HEX, HIGH_HEX),
            List.of(MID_HEX, MID_HEX),
            100
        );

        // Distinct kw: [LOW_HEX(1), MID_HEX(2), HIGH_HEX(3)]; distinct sem: [MID_HEX(1)]
        // MID_HEX: 1/62 + 1/61 = 123/3782; LOW_HEX: 1/61; HIGH_HEX: 1/63
        assertThat(fused).containsExactly(
            new FusedEntry(MID_HEX, new RrfScore(123, 3782)),
            new FusedEntry(LOW_HEX, new RrfScore(1, 61)),
            new FusedEntry(HIGH_HEX, new RrfScore(1, 63))
        );
    }

    @Test
    void handlesEmptyListsAndCapsEachListAtPoolSizeUpToTwoTimesPoolSize() {
        assertThat(ReciprocalRankFusion.fuse(List.of(), List.of(), 100)).isEmpty();
        assertThat(ReciprocalRankFusion.fuse(null, List.of(LOW_HEX), 100)).containsExactly(
            new FusedEntry(LOW_HEX, new RrfScore(1, 61))
        );

        List<UUID> kw = IntStream.range(0, 120)
            .mapToObj(i -> new UUID(0x1000000000004000L, 0x8000000000000000L + i))
            .toList();
        List<UUID> sem = IntStream.range(0, 120)
            .mapToObj(i -> new UUID(0x2000000000004000L, 0x8000000000000000L + i))
            .toList();
        var fused = ReciprocalRankFusion.fuse(kw, sem, 100);
        assertThat(fused).hasSize(200);
        assertThat(fused.getFirst().score()).isEqualTo(new RrfScore(1, 61));
        assertThat(fused.getLast().score()).isEqualTo(new RrfScore(1, 160));
    }

    @Test
    void keysetContinuationPaginatesLosslesslyAcrossTiesAndRemovals() {
        var fused = ReciprocalRankFusion.fuse(
            List.of(HIGH_HEX, LOW_HEX, MID_HEX),
            List.of(LOW_HEX, HIGH_HEX, TOP_HEX),
            100
        );
        // Order: LOW_HEX (123/3782), HIGH_HEX (123/3782), MID_HEX (1/63), TOP_HEX (1/63)
        assertThat(ReciprocalRankFusion.after(fused, fused.get(0))).containsExactly(
            fused.get(1),
            fused.get(2),
            fused.get(3)
        );
        // Simulate LOW_HEX deleted before next page; continuation after LOW_HEX still starts at HIGH_HEX.
        var afterDelete = fused.subList(1, fused.size());
        assertThat(ReciprocalRankFusion.after(afterDelete, fused.get(0))).containsExactly(
            fused.get(1),
            fused.get(2),
            fused.get(3)
        );
        assertThat(ReciprocalRankFusion.after(fused, fused.getLast())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "1", "0/61", "1/0", "-1/61", "2/62", "3/61", "1/30", "1/61/2", "a/b" })
    void rejectsMalformedUnreducedOrOutOfBoundsRrfScores(String bad) {
        assertThat(RrfScore.parse(bad)).isNull();
    }

    @Test
    void rejectsInvalidPoolSizeAndRanks() {
        assertThatIllegalArgumentException().isThrownBy(() ->
            ReciprocalRankFusion.fuse(List.of(), List.of(), 0)
        );
        assertThatIllegalArgumentException().isThrownBy(() -> RrfScore.ofRank(0));
        assertThatIllegalArgumentException().isThrownBy(() -> RrfScore.ofRanks(1, 0));
    }
}
