package dev.minecraftharness.agent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentRetryPolicyTest {

    @Test
    void detectsTokenBudgetRejections() {
        assertTrue(AgentRetryPolicy.isTokenLimitError(
            "{\"error\":{\"message\":\"max_completion_tokens is too large: 65536\"}}"));
        assertTrue(AgentRetryPolicy.isTokenLimitError(
            "maximum context length exceeded; reduce max_tokens"));
        assertTrue(AgentRetryPolicy.isTokenLimitError(
            "context_length_exceeded: too many tokens in request"));
        assertTrue(AgentRetryPolicy.isTokenLimitError(
            "invalid value for max_completion_tokens"));
    }

    @Test
    void ignoresUnrelatedErrors() {
        assertFalse(AgentRetryPolicy.isTokenLimitError(null));
        assertFalse(AgentRetryPolicy.isTokenLimitError(""));
        assertFalse(AgentRetryPolicy.isTokenLimitError("invalid api key"));
        assertFalse(AgentRetryPolicy.isTokenLimitError("rate limit exceeded"));
        assertFalse(AgentRetryPolicy.isTokenLimitError("reasoning_effort is not supported"));
    }

    @Test
    void reducesBudgetByHalfWithFloor() {
        assertEquals(32768, AgentRetryPolicy.reducedCompletionBudget(65536));
        assertEquals(8192, AgentRetryPolicy.reducedCompletionBudget(16384));
        assertEquals(1024, AgentRetryPolicy.reducedCompletionBudget(1024));
        assertEquals(1024, AgentRetryPolicy.reducedCompletionBudget(1500));
    }

    @Test
    void detectsLengthTruncation() {
        assertTrue(AgentRetryPolicy.isTruncated("length"));
        assertTrue(AgentRetryPolicy.isTruncated("LENGTH"));
        assertFalse(AgentRetryPolicy.isTruncated("stop"));
        assertFalse(AgentRetryPolicy.isTruncated(null));
    }

    @Test
    void nudgesOnlyBeforeAnyToolCallAndWithinBudget() {
        assertTrue(AgentRetryPolicy.shouldCorrectMissingToolCall(false, 0));
        assertTrue(AgentRetryPolicy.shouldCorrectMissingToolCall(false, 2));
        assertFalse(AgentRetryPolicy.shouldCorrectMissingToolCall(false, 3));
        assertFalse(AgentRetryPolicy.shouldCorrectMissingToolCall(true, 0));
    }
}
