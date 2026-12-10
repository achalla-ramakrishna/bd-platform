package com.codewalnut.bd.assist;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** Home's AI read (ADR-0029): one structured Claude call, no tools. */
class ClaudeInsightWriter implements InsightWriter {

    private final AnthropicClient client;
    private final String model;

    ClaudeInsightWriter(AnthropicClient client, String model) {
        this.client = client;
        this.model = model;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    record InsightOut(@JsonPropertyDescription("WIN, RISK, OPPORTUNITY or TREND") String kind,
                      @JsonPropertyDescription("One sentence, specific, using the numbers given") String text) {}

    record MoveOut(@JsonPropertyDescription("One action for today, starting with a verb, under 90 characters") String text,
                   @JsonPropertyDescription("A link from the list of pages, copied exactly") String link) {}

    record Out(@JsonPropertyDescription("One encouraging, specific line to start the day, under 110 characters") String headline,
               @JsonPropertyDescription("Exactly three insights") List<InsightOut> insights,
               @JsonPropertyDescription("Exactly three moves for today, most valuable first") List<MoveOut> moves) {}

    @Override
    public Result write(Request r) {
        StringBuilder pages = new StringBuilder();
        r.pages().forEach((link, what) -> pages.append(link).append(" : ").append(what).append('\n'));
        String prompt = """
            You are the BD coach in BeeDi, CodeWalnut's business development platform. Write %s's morning read of the \
            %s numbers for %s: a headline, three insights and three moves for today.

            Rules: use only the numbers and items below, and never invent a number, name or event. Be specific and \
            encouraging, like a good sales leader: celebrate real progress, name the biggest risk plainly, and point to \
            the best opportunity. Moves are concrete things to do today, most valuable first: answering people who \
            replied comes before new outreach. Each move's link must be copied exactly from the list of pages. Plain \
            words, no jargon, no exclamation marks.

            <numbers>
            %s
            </numbers>

            <gcc_news>
            %s
            </gcc_news>

            <pages>
            %s</pages>
            """.formatted(r.personName(), "MINE".equals(r.scope()) ? "personal" : "team", r.day(), String.join("\n", r.facts()),
                r.pulse().isEmpty() ? "(none)" : String.join("\n", r.pulse()), pages);
        StructuredMessageCreateParams<Out> params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(4000L)
            .outputConfig(Out.class)
            .addUserMessage(prompt)
            .putAllAdditionalHeaders(Fallbacks.headers(model))
            .putAllAdditionalBodyProperties(Fallbacks.body(model))
            .build();
        StructuredMessage<Out> response;
        try {
            response = client.messages().create(params);
        } catch (AnthropicServiceException e) {
            throw new ResearchException(ClaudeErrors.explain(e));
        }
        if (response.stopReason().map(StopReason.REFUSAL::equals).orElse(false)) {
            throw new ResearchException("The morning read could not be written.");
        }
        Out o = response.content().stream().flatMap(b -> b.text().stream()).map(t -> t.text()).findFirst()
            .orElseThrow(() -> new ResearchException("Nothing came back."));
        Set<String> kinds = Set.of("WIN", "RISK", "OPPORTUNITY", "TREND");
        List<Insight> insights = o.insights() == null ? List.of() : o.insights().stream().limit(3)
            .map(i -> new Insight(i.kind() != null && kinds.contains(i.kind().toUpperCase(Locale.ROOT)) ? i.kind().toUpperCase(Locale.ROOT)
                : "TREND", i.text())).toList();
        // Links only from the allowed pages; anything else goes to Home.
        List<Move> moves = o.moves() == null ? List.of() : o.moves().stream().limit(3)
            .map(m -> new Move(m.text(), m.link() != null && r.pages().containsKey(m.link().strip()) ? m.link().strip() : "/")).toList();
        return new Result(new Brief(o.headline(), insights, moves), model);
    }
}
