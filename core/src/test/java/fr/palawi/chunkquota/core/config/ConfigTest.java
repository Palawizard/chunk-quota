package fr.palawi.chunkquota.core.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.chunkquota.core.rules.Rule;
import fr.palawi.chunkquota.core.rules.RuleKind;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConfigTest {
    @Test
    void defaultsAreTheOnesOfTheSpec() {
        Config config = Config.defaults();
        assertEquals(300, config.alertsCooldownSeconds());
        assertEquals(10, config.alertsMaxLinesPerMinute());
        assertEquals(60, config.markersLifetimeSeconds());
        assertEquals(16, config.markersMaxPerShow());
        assertEquals(200, config.incidentsKeep());
        assertEquals(60, config.incidentsCloseAfterSeconds());
        assertEquals(List.of(), config.ignoredDimensions());
        assertEquals(300, config.recountSeconds());
        assertEquals(4, config.recountChunksPerTick());
        assertEquals(20, config.actionsMaxPerMinute());
        assertEquals(60, config.removeEntitiesSeconds());
        assertEquals(50, config.removeEntitiesMaxPerPass());
        assertEquals(16, config.removeBlocksMaxPerPass());
    }

    @Test
    void everyActionIsOffByDefault() {
        Config config = Config.defaults();
        assertFalse(config.denyEntities());
        assertFalse(config.denyBlocks());
        assertFalse(config.removeEntities());
        assertFalse(config.removeBlocks());
    }

    @Test
    void shipsTheStarterRules() {
        List<Rule> rules = Config.defaults().rules().rules();
        assertEquals(
                List.of(
                        "hoppers",
                        "spawners",
                        "farm-animals",
                        "villagers",
                        "armor-stands",
                        "item-frames",
                        "block-entities"),
                rules.stream().map(Rule::name).toList());
        assertEquals(
                List.of(48, 8, 60, 40, 32, 64, 1024),
                rules.stream().map(Rule::limit).toList());
        assertEquals(RuleKind.BLOCKS, rules.get(6).kind());
        assertEquals("block_entities", rules.get(6).targets().get(0).toString());
        assertEquals(7, rules.get(2).targets().size());
    }

    @Test
    void readsEveryKey() throws Exception {
        Config config = Config.fromJson("""
                {
                  "alerts": {"cooldownSeconds": 0, "maxLinesPerMinute": 3},
                  "markers": {"lifetimeSeconds": 30, "maxPerShow": 8},
                  "incidents": {"keep": 50, "closeAfterSeconds": 10},
                  "dimensions": {"ignored": ["minecraft:the_end", "minecraft:the_end", "mymod:mining"]},
                  "rules": [{"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 30}],
                  "recount": {"seconds": 120, "chunksPerTick": 16},
                  "actions": {
                    "maxPerMinute": 5,
                    "denyEntities": {"enabled": true},
                    "denyBlocks": {"enabled": true},
                    "removeEntities": {"enabled": true, "seconds": 30, "maxPerPass": 10},
                    "removeBlocks": {"enabled": true, "maxPerPass": 4}
                  }
                }
                """);
        assertEquals(0, config.alertsCooldownSeconds());
        assertEquals(3, config.alertsMaxLinesPerMinute());
        assertEquals(30, config.markersLifetimeSeconds());
        assertEquals(8, config.markersMaxPerShow());
        assertEquals(50, config.incidentsKeep());
        assertEquals(10, config.incidentsCloseAfterSeconds());
        assertEquals(List.of("minecraft:the_end", "mymod:mining"), config.ignoredDimensions());
        assertEquals(1, config.rules().size());
        assertEquals(120, config.recountSeconds());
        assertEquals(16, config.recountChunksPerTick());
        assertEquals(5, config.actionsMaxPerMinute());
        assertTrue(config.denyEntities());
        assertTrue(config.denyBlocks());
        assertTrue(config.removeEntities());
        assertEquals(30, config.removeEntitiesSeconds());
        assertEquals(10, config.removeEntitiesMaxPerPass());
        assertTrue(config.removeBlocks());
        assertEquals(4, config.removeBlocksMaxPerPass());
    }

    @Test
    void anEmptyRuleListTurnsCountingOff() throws Exception {
        assertEquals(0, Config.fromJson("{\"rules\": []}").rules().size());
    }

    @Test
    void missingKeysTakeDefaultsAndUnknownKeysAreKept() throws Exception {
        Config config = Config.fromJson("""
                {"zFirst": [1], "alerts": {"cooldownSeconds": 60, "extra": "x"},
                 "rules": [{"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 30, "note": "kept"}]}
                """);
        assertEquals(60, config.alertsCooldownSeconds());
        assertEquals(10, config.alertsMaxLinesPerMinute());
        Map<?, ?> written = (Map<?, ?>) Json.parse(config.toJson());
        assertEquals("zFirst", written.keySet().iterator().next(), "unknown keys stay where they were");
        Map<?, ?> alerts = (Map<?, ?>) written.get("alerts");
        assertEquals("x", alerts.get("extra"));
        assertEquals(new BigDecimal("60"), alerts.get("cooldownSeconds"));
        assertEquals(new BigDecimal("10"), alerts.get("maxLinesPerMinute"));
        Map<?, ?> rule = (Map<?, ?>) ((List<?>) written.get("rules")).get(0);
        assertEquals("kept", rule.get("note"));
        Map<?, ?> removeBlocks = (Map<?, ?>) ((Map<?, ?>) written.get("actions")).get("removeBlocks");
        assertEquals(false, removeBlocks.get("enabled"));
        assertEquals(config.toJson(), Config.fromJson(config.toJson()).toJson(), "writing twice changes nothing");
    }

    @Test
    void writesTheStarterRulesWhenTheKeyIsMissing() throws Exception {
        Config written = Config.fromJson(Config.defaults().toJson());
        assertEquals(7, written.rules().size());
        assertEquals(Config.defaults().toJson(), written.toJson());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "[] | the config must be a JSON object",
                "{'alerts': 5} | alerts must be an object",
                "{'alerts': {'cooldownSeconds': -1}} | alerts.cooldownSeconds must be a whole number from 0 to 86400",
                "{'alerts': {'maxLinesPerMinute': 0}} | alerts.maxLinesPerMinute must be a whole number from 1 to 1000",
                "{'markers': {'lifetimeSeconds': 1.5}} | markers.lifetimeSeconds must be a whole number from 1 to 3600",
                "{'markers': {'maxPerShow': 257}} | markers.maxPerShow must be a whole number from 1 to 256",
                "{'incidents': {'keep': 0}} | incidents.keep must be a whole number from 1 to 10000",
                "{'incidents': {'closeAfterSeconds': '60'}} | incidents.closeAfterSeconds must be a whole number from 0 to 86400",
                "{'dimensions': {'ignored': 'minecraft:the_end'}} | dimensions.ignored must be a list of dimension ids",
                "{'dimensions': {'ignored': ['the_end']}} | dimensions.ignored[0] must be a dimension id such as \"minecraft:the_end\"",
                "{'rules': {}} | rules must be a list of rules",
                "{'rules': [{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': -2}]} | rules[0].limit must be a whole number from 0 to 1000000",
                "{'recount': {'seconds': 0}} | recount.seconds must be a whole number from 1 to 86400",
                "{'recount': {'chunksPerTick': 1001}} | recount.chunksPerTick must be a whole number from 1 to 1000",
                "{'actions': {'maxPerMinute': -1}} | actions.maxPerMinute must be a whole number from 0 to 10000",
                "{'actions': {'denyEntities': true}} | actions.denyEntities must be an object",
                "{'actions': {'denyBlocks': {'enabled': 'yes'}}} | actions.denyBlocks.enabled must be true or false",
                "{'actions': {'removeEntities': {'seconds': 0}}} | actions.removeEntities.seconds must be a whole number from 1 to 86400",
                "{'actions': {'removeEntities': {'maxPerPass': 10001}}} | actions.removeEntities.maxPerPass must be a whole number from 0 to 10000",
                "{'actions': {'removeBlocks': {'enabled': 1}}} | actions.removeBlocks.enabled must be true or false",
            })
    void anErrorNamesTheKey(String text, String message) {
        assertEquals(
                message,
                assertThrows(JsonException.class, () -> Config.fromJson(text.replace('\'', '"')))
                        .getMessage());
    }

    @Test
    void aMissingFileIsWrittenWithTheDefaults(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("config").resolve("chunkquota.json");
        Config.Loaded loaded = Config.startup(file);
        assertNull(loaded.error());
        assertEquals(Config.defaults().toJson(), Files.readString(file, StandardCharsets.UTF_8));
        assertFalse(Files.exists(temp.resolve("config").resolve("chunkquota.json.tmp")));
        assertEquals(7, loaded.config().rules().size());
    }

    @Test
    void aBrokenFileFallsBackToTheDefaultsAndIsLeftAlone(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("chunkquota.json");
        String broken = "{\"actions\": {\"removeBlocks\": {\"enabled\": true, \"maxPerPass\": -4}}}";
        Files.writeString(file, broken, StandardCharsets.UTF_8);
        Config.Loaded loaded = Config.startup(file);
        assertEquals(file + ": actions.removeBlocks.maxPerPass must be a whole number from 0 to 10000", loaded.error());
        assertFalse(loaded.config().removeBlocks());
        assertEquals(Config.defaults().toJson(), loaded.config().toJson());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void anUnreadableFileFallsBackToTheDefaults(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("chunkquota.json");
        Files.createDirectory(file);
        Config.Loaded loaded = Config.startup(file);
        assertTrue(loaded.error().startsWith("cannot read " + file + ": IOException"), loaded.error());
        assertFalse(loaded.config().denyEntities());
        assertTrue(Files.isDirectory(file));
    }

    @Test
    void readsAFileThatStartsWithAByteOrderMark(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("chunkquota.json");
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = "{\"alerts\": {\"cooldownSeconds\": 5}}".getBytes(StandardCharsets.UTF_8);
        byte[] content = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, content, 0, bom.length);
        System.arraycopy(body, 0, content, bom.length, body.length);
        Files.write(file, content);
        Config.Loaded loaded = Config.startup(file);
        assertNull(loaded.error());
        assertEquals(5, loaded.config().alertsCooldownSeconds());
        assertArrayEquals(content, Files.readAllBytes(file));
    }

    @Test
    void namesAWriteFailureAsOne(@TempDir Path temp) throws Exception {
        Path blocker = temp.resolve("config");
        Files.writeString(blocker, "a file where the config folder should be", StandardCharsets.UTF_8);
        Config.Loaded loaded = Config.startup(blocker.resolve("chunkquota.json"));
        assertTrue(
                loaded.error().startsWith("cannot write the defaults to " + blocker.resolve("chunkquota.json") + ": "),
                loaded.error());
        assertFalse(loaded.config().removeEntities());
    }

    @Test
    void anExistingFileIsReadAsItIs(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("chunkquota.json");
        Files.writeString(file, "{\"alerts\": {\"cooldownSeconds\": 5}}", StandardCharsets.UTF_8);
        Config.Loaded loaded = Config.startup(file);
        assertNull(loaded.error());
        assertEquals(5, loaded.config().alertsCooldownSeconds());
        assertEquals("{\"alerts\": {\"cooldownSeconds\": 5}}", Files.readString(file, StandardCharsets.UTF_8));
    }
}
