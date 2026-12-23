package com.example.signupbackend.builder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class BuilderEvaluationTest {
    @Test
    void repeatedBatchesShareARequestCeilingAndCannotEraseTheCount(@TempDir Path folder) throws Exception {
        Path ledger = folder.resolve("calls");
        LiveBuilderFixture.reserveCall(ledger, 2);
        LiveBuilderFixture.reserveCall(ledger, 2);
        assertThrows(IllegalStateException.class,() -> LiveBuilderFixture.reserveCall(ledger, 2));
        assertEquals(2, Files.size(ledger));
        assertThrows(IllegalStateException.class,() -> LiveBuilderFixture.reserveCall(ledger, 1));
        assertEquals(2, Files.size(ledger));
    }

    @Test
    void syntheticControlsStartFromAReadyDraftWithNoQuestionSelectedByTheModel() {
        var validator = new PlanValidator();
        for (int i = 1; i <= SyntheticBuilderDialogueControlTest.MESSAGES.size(); i++) {
            var draft = SyntheticBuilderDialogueControlTest.initial(i);
            var check = validator.check(draft, BuilderWorkflowTest.CAPS);
            assertTrue(check.ready(),check.toString());
            assertNull(draft.pendingChange);
            assertTrue(draft.undo.isEmpty());
        }
    }

    @Test
    void onlyStripSourceKeysWhenMatchingEvaluationLabels() {
        assertEquals("quota:12:2",LiveBuilderFixture.questionType("quota:12:0123456789abcdef:2"));
        assertEquals("speed:3",LiveBuilderFixture.questionType("speed:0123456789abcdef:3"));
        assertEquals("speed:3",LiveBuilderFixture.questionType("speed:3"));
        assertEquals("eventQuota:0123456789abcdef:3",
                LiveBuilderFixture.questionType("eventQuota:0123456789abcdef:3"));
    }
}
