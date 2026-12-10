package com.codewalnut.bd.assist;

import java.time.LocalDate;
import java.util.List;

/**
 * GCC Pulse (ADR-0028): finds GCC news and events on the public web (never LinkedIn pages), and reads a post or article
 * someone pasted. Each item carries its source link; the sweep keeps only links that came from its own searches.
 */
public interface PulseFinder {

    List<String> KINDS = List.of("NEW_CENTRE", "EXPANSION", "LEADERSHIP", "HIRING", "EVENT", "DEAL", "OTHER");

    /** Dates are ISO or empty. {@code kind} is one of {@link #KINDS}. */
    record Item(String kind, String title, String summary, String company, String city, String happenedOn, String eventOn,
                String url, String sourceName, String whyItMatters) {}

    record Result(List<Item> items, String model) {}

    boolean enabled();

    /** News from the last week in these cities, and events in the next 60 days. {@code known}: recent titles, to skip. */
    Result sweep(List<String> cities, LocalDate today, List<String> known);

    /** One item from text a person pasted (a LinkedIn post, an article); {@code url} as they gave it, or null. */
    Item read(String text, String url, LocalDate today);
}
