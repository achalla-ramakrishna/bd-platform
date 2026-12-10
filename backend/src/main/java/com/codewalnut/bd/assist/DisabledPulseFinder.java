package com.codewalnut.bd.assist;

import java.time.LocalDate;
import java.util.List;

/** Used when no Anthropic API key is set: people add items by hand. */
class DisabledPulseFinder implements PulseFinder {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public Result sweep(List<String> cities, LocalDate today, List<String> known) {
        throw new ResearchException("The news sweep needs ANTHROPIC_API_KEY.");
    }

    @Override
    public Item read(String text, String url, LocalDate today) {
        throw new ResearchException("Reading a post needs ANTHROPIC_API_KEY. Fill in the fields instead.");
    }
}
