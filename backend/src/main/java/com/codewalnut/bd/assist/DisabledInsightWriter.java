package com.codewalnut.bd.assist;

/** Used when no Anthropic API key is set: Home falls back to rules. */
class DisabledInsightWriter implements InsightWriter {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public Result write(Request request) {
        throw new ResearchException("The AI read needs ANTHROPIC_API_KEY.");
    }
}
