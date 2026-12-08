package com.codewalnut.bd.assist;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.anthropic.core.JsonValue;

/**
 * Server-side fallbacks: when a model declines a request, Anthropic retries it on a fallback model. Claude Haiku
 * doesn't offer them (the request would be refused), so Haiku calls go without.
 */
final class Fallbacks {

    private Fallbacks() {
    }

    static boolean supported(String model) {
        return model != null && !model.toLowerCase(Locale.ROOT).startsWith("claude-haiku");
    }

    static Map<String, List<String>> headers(String model) {
        return supported(model) ? Map.of("anthropic-beta", List.of("server-side-fallback-2026-07-01")) : Map.of();
    }

    static Map<String, JsonValue> body(String model) {
        return supported(model) ? Map.of("fallbacks", JsonValue.from("default")) : Map.of();
    }
}
