package fr.palawi.chunkquota.core.rules;

import fr.palawi.chunkquota.core.config.JsonException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The rules of the config, in file order; a rule's index is its place in this list. Read from
 * the parsed value of the {@code rules} key (RULE-01). Unknown keys inside a rule are allowed and
 * left alone; a known key with a wrong type or value is an error that names it.
 */
public final class RuleSet {
    public static final int MAX_LIMIT = 1_000_000;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.+-]+");

    private final List<Rule> rules;

    public RuleSet(List<Rule> rules) {
        this.rules = List.copyOf(rules);
    }

    /**
     * Reads a list of rules.
     *
     * @param key the config key of the list, used in error messages
     */
    public static RuleSet read(Object value, String key) throws JsonException {
        if (!(value instanceof List<?> list)) {
            throw new JsonException(key + " must be a list of rules");
        }
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String at = key + "[" + i + "]";
            if (!(list.get(i) instanceof Map<?, ?> entry)) {
                throw new JsonException(at + " must be an object");
            }
            Rule rule = readRule(entry, at);
            for (int j = 0; j < rules.size(); j++) {
                if (rules.get(j).name().equals(rule.name())) {
                    throw new JsonException(
                            at + ".name \"" + rule.name() + "\" is already used by " + key + "[" + j + "]");
                }
            }
            rules.add(rule);
        }
        return new RuleSet(rules);
    }

    private static Rule readRule(Map<?, ?> entry, String at) throws JsonException {
        String name = string(entry, at, "name");
        if (!NAME.matcher(name).matches()) {
            throw new JsonException(at + ".name must use only letters, digits and _ . + -");
        }
        RuleKind kind = RuleKind.fromId(string(entry, at, "kind"));
        if (kind == null) {
            throw new JsonException(at + ".kind must be \"entities\" or \"blocks\"");
        }
        List<Target> targets = new ArrayList<>();
        List<?> targetValues = list(entry, at, "targets");
        if (targetValues.isEmpty()) {
            throw new JsonException(at + ".targets must list at least one target");
        }
        for (int i = 0; i < targetValues.size(); i++) {
            String targetAt = at + ".targets[" + i + "]";
            if (!(targetValues.get(i) instanceof String text)) {
                throw new JsonException(targetAt + " must be a string");
            }
            try {
                Target target = Target.parse(text, kind);
                if (!targets.contains(target)) {
                    targets.add(target);
                }
            } catch (IllegalArgumentException e) {
                throw new JsonException(targetAt + ": " + e.getMessage());
            }
        }
        int limit = limit(entry, at);
        List<String> dimensions = new ArrayList<>();
        if (entry.containsKey("dimensions")) {
            List<?> dimensionValues = list(entry, at, "dimensions");
            if (dimensionValues.isEmpty()) {
                throw new JsonException(at + ".dimensions must list at least one dimension, or be left out for all");
            }
            for (int i = 0; i < dimensionValues.size(); i++) {
                if (!(dimensionValues.get(i) instanceof String id)
                        || !Target.RESOURCE_ID.matcher(id).matches()) {
                    throw new JsonException(
                            at + ".dimensions[" + i + "] must be a dimension id such as \"minecraft:overworld\"");
                }
                if (!dimensions.contains(id)) {
                    dimensions.add(id);
                }
            }
        }
        return new Rule(name, kind, targets, limit, dimensions);
    }

    private static String string(Map<?, ?> entry, String at, String key) throws JsonException {
        Object value = required(entry, at, key);
        if (value instanceof String text && !text.isEmpty()) {
            return text;
        }
        throw new JsonException(at + "." + key + " must be a non-empty string");
    }

    private static List<?> list(Map<?, ?> entry, String at, String key) throws JsonException {
        if (required(entry, at, key) instanceof List<?> values) {
            return values;
        }
        throw new JsonException(at + "." + key + " must be a list");
    }

    private static int limit(Map<?, ?> entry, String at) throws JsonException {
        if (required(entry, at, "limit") instanceof BigDecimal number) {
            try {
                int limit = number.intValueExact();
                if (limit >= 0 && limit <= MAX_LIMIT) {
                    return limit;
                }
            } catch (ArithmeticException e) {
                // not a whole number in range: reported below
            }
        }
        throw new JsonException(at + ".limit must be a whole number from 0 to " + MAX_LIMIT);
    }

    private static Object required(Map<?, ?> entry, String at, String key) throws JsonException {
        if (!entry.containsKey(key)) {
            throw new JsonException(at + "." + key + " is missing");
        }
        return entry.get(key);
    }

    public List<Rule> rules() {
        return rules;
    }

    public int size() {
        return rules.size();
    }

    public Rule get(int index) {
        return rules.get(index);
    }

    /** The index of the rule with this name, or -1. */
    public int indexOf(String name) {
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** A matcher for the rules of one kind, with an empty cache. */
    /**
     * The ids and tags that name nothing the game knows, as {@code rule target}, in config order:
     * a typo or a mod not installed, which the rule then never counts.
     */
    public <B, E> List<String> unknownTargets(TargetFacts<B> blockFacts, TargetFacts<E> entityFacts) {
        List<String> unknown = new ArrayList<>();
        for (Rule rule : rules) {
            TargetFacts<?> facts = rule.kind() == RuleKind.BLOCKS ? blockFacts : entityFacts;
            for (Target target : rule.targets()) {
                boolean known = switch (target.type()) {
                    case ID -> facts.knownId(target.value());
                    case TAG -> facts.knownTag(target.value());
                    case GROUP -> true;
                };
                if (!known) {
                    unknown.add(rule.name() + " " + target);
                }
            }
        }
        return unknown;
    }

    public <K> RuleMatcher<K> matcher(RuleKind kind, TargetFacts<K> facts) {
        return new RuleMatcher<>(this, kind, facts);
    }
}
