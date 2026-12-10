import java.util.List;
import java.util.Map;

/**
 * Packet ids of one protocol version, by name: incoming ids, then outgoing ones ending in
 * {@code Out}. A packet that does not exist in that version has no entry.
 */
record JoinBotProfile(
        String minecraft,
        int protocol,
        boolean configurationPhase,
        boolean helloHasOptionalUuid,
        boolean particleStatusInClientInfo,
        boolean teleportIdFirst,
        Map<String, Integer> ids) {
    int id(String packet) {
        return ids.getOrDefault(packet, -1);
    }

    // 1.20.1 (protocol 763): ids are the registration order in ConnectionProtocol.
    static final JoinBotProfile MC_1_20_1 = new JoinBotProfile(
            "1.20.1",
            763,
            false,
            true,
            false,
            false,
            Map.ofEntries(
                    Map.entry("loginDisconnect", 0),
                    Map.entry("loginSuccess", 2),
                    Map.entry("loginCompression", 3),
                    Map.entry("loginCustomQuery", 4),
                    Map.entry("loginCustomQueryAnswer", 2),
                    Map.entry("playDisconnect", 26),
                    Map.entry("playKeepAlive", 35),
                    Map.entry("playLogin", 40),
                    Map.entry("playPing", 50),
                    Map.entry("playPlayerPosition", 60),
                    Map.entry("playSystemChat", 100),
                    Map.entry("playAcceptTeleportationOut", 0),
                    Map.entry("playClientInformationOut", 8),
                    Map.entry("playKeepAliveOut", 18),
                    Map.entry("playMovePlayerPosRotOut", 21),
                    Map.entry("playPongOut", 32)));

    // 1.21.1 (protocol 767) and 26.3 (protocol 777): ids from the server's generated packets.json report.
    // The packets the smoke test observes (entities, blocks, slots, action bar, commands) are only
    // listed for 1.21.1, the band of the first release.
    static final JoinBotProfile MC_1_21_1 = new JoinBotProfile(
            "1.21.1",
            767,
            true,
            false,
            false,
            false,
            Map.ofEntries(
                    Map.entry("loginDisconnect", 0),
                    Map.entry("loginSuccess", 2),
                    Map.entry("loginCompression", 3),
                    Map.entry("loginCustomQuery", 4),
                    Map.entry("loginCookieRequest", 5),
                    Map.entry("loginAcknowledged", 3),
                    Map.entry("loginCustomQueryAnswer", 2),
                    Map.entry("loginCookieResponse", 4),
                    Map.entry("cfgCookieRequest", 0),
                    Map.entry("cfgDisconnect", 2),
                    Map.entry("cfgFinish", 3),
                    Map.entry("cfgKeepAlive", 4),
                    Map.entry("cfgPing", 5),
                    Map.entry("cfgSelectKnownPacks", 14),
                    Map.entry("playAddEntity", 1),
                    Map.entry("playBlockUpdate", 9),
                    Map.entry("playContainerSetContent", 19),
                    Map.entry("playContainerSetSlot", 21),
                    Map.entry("playRemoveEntities", 66),
                    Map.entry("playSectionBlocksUpdate", 73),
                    Map.entry("playSetActionBarText", 76),
                    Map.entry("playSetEntityData", 88),
                    Map.entry("playChatCommandOut", 4),
                    Map.entry("cfgClientInformationOut", 0),
                    Map.entry("cfgCookieResponseOut", 1),
                    Map.entry("cfgFinishOut", 3),
                    Map.entry("cfgKeepAliveOut", 4),
                    Map.entry("cfgPongOut", 5),
                    Map.entry("cfgSelectKnownPacksOut", 7),
                    Map.entry("playChunkBatchFinished", 12),
                    Map.entry("playDisconnect", 29),
                    Map.entry("playKeepAlive", 38),
                    Map.entry("playLogin", 43),
                    Map.entry("playPing", 53),
                    Map.entry("playPlayerPosition", 64),
                    Map.entry("playStartConfiguration", 105),
                    Map.entry("playSystemChat", 108),
                    Map.entry("playAcceptTeleportationOut", 0),
                    Map.entry("playChunkBatchReceivedOut", 8),
                    Map.entry("playClientInformationOut", 10),
                    Map.entry("playConfigurationAcknowledgedOut", 12),
                    Map.entry("playKeepAliveOut", 24),
                    Map.entry("playMovePlayerPosRotOut", 27),
                    Map.entry("playPongOut", 39),
                    // Registration order of SERVERBOUND_TEMPLATE in GameProtocols.
                    Map.entry("playUseItemOnOut", 56)));

    static final JoinBotProfile MC_26_3 = new JoinBotProfile(
            "26.3",
            777,
            true,
            false,
            true,
            true,
            Map.ofEntries(
                    Map.entry("loginDisconnect", 0),
                    Map.entry("loginSuccess", 2),
                    Map.entry("loginCompression", 3),
                    Map.entry("loginCustomQuery", 4),
                    Map.entry("loginCookieRequest", 5),
                    Map.entry("loginAcknowledged", 3),
                    Map.entry("loginCustomQueryAnswer", 2),
                    Map.entry("loginCookieResponse", 4),
                    Map.entry("cfgCookieRequest", 0),
                    Map.entry("cfgDisconnect", 2),
                    Map.entry("cfgFinish", 3),
                    Map.entry("cfgKeepAlive", 4),
                    Map.entry("cfgPing", 5),
                    Map.entry("cfgSelectKnownPacks", 15),
                    Map.entry("cfgCodeOfConduct", 20),
                    Map.entry("cfgClientInformationOut", 0),
                    Map.entry("cfgCookieResponseOut", 1),
                    Map.entry("cfgFinishOut", 3),
                    Map.entry("cfgKeepAliveOut", 4),
                    Map.entry("cfgPongOut", 5),
                    Map.entry("cfgSelectKnownPacksOut", 7),
                    Map.entry("cfgAcceptCodeOfConductOut", 9),
                    Map.entry("playChunkBatchFinished", 11),
                    Map.entry("playDisconnect", 32),
                    Map.entry("playKeepAlive", 45),
                    Map.entry("playLogin", 50),
                    Map.entry("playPing", 62),
                    Map.entry("playPlayerPosition", 73),
                    Map.entry("playStartConfiguration", 120),
                    Map.entry("playSystemChat", 124),
                    Map.entry("playAcceptTeleportationOut", 0),
                    Map.entry("playChunkBatchReceivedOut", 11),
                    Map.entry("playClientInformationOut", 14),
                    Map.entry("playClientTickEndOut", 13),
                    Map.entry("playConfigurationAcknowledgedOut", 16),
                    Map.entry("playKeepAliveOut", 28),
                    Map.entry("playMovePlayerPosRotOut", 31),
                    Map.entry("playPlayerLoadedOut", 44),
                    Map.entry("playPongOut", 45)));

    static final List<JoinBotProfile> ALL = List.of(MC_1_20_1, MC_1_21_1, MC_26_3);
}
