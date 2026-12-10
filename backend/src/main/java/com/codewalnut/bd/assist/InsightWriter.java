package com.codewalnut.bd.assist;

import java.util.List;

/**
 * Home (ADR-0029): an AI read of the dashboard's numbers: a headline, three insights and three moves for today. No
 * tools; it may only use the numbers it is given, and links come from the list it is given.
 */
public interface InsightWriter {

    /** {@code facts}: the numbers as lines of text; {@code pages}: link → what is there, the only links allowed. */
    record Request(String personName, String scope, String day, List<String> facts, List<String> pulse,
                   java.util.Map<String, String> pages) {}

    /** {@code kind}: WIN, RISK, OPPORTUNITY or TREND. */
    record Insight(String kind, String text) {}

    record Move(String text, String link) {}

    record Brief(String headline, List<Insight> insights, List<Move> moves) {}

    record Result(Brief brief, String model) {}

    boolean enabled();

    Result write(Request request);
}
