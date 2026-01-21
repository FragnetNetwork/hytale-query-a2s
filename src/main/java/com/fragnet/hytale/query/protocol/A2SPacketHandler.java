package com.fragnet.hytale.query.protocol;

import com.hypixel.hytale.common.util.java.ManifestUtil;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.protocol.ProtocolSettings;
import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.Options;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import com.hypixel.hytale.server.core.universe.Universe;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.socket.DatagramPacket;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;

public final class A2SPacketHandler extends SimpleChannelInboundHandler<DatagramPacket> {

    private static final byte PROTO_VER = 0x11;
    private static final byte ENV = detectOS();

    private final HytaleLogger log;
    private final int gamePort;

    public A2SPacketHandler(HytaleLogger log) {
        this.log = log;
        this.gamePort = Options.getOptionSet().valuesOf(Options.BIND).getFirst().getPort();
    }

    private static byte detectOS() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) return A2SProtocol.ENVIRONMENT_WINDOWS;
        if (os.contains("mac")) return A2SProtocol.ENVIRONMENT_MAC;
        return A2SProtocol.ENVIRONMENT_LINUX;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, DatagramPacket pkt) {
        ByteBuf buf = pkt.content();
        if (buf.readableBytes() < 5) return;
        if (buf.readIntLE() != A2SProtocol.PACKET_HEADER) return;

        ByteBuf resp = dispatch(buf.readByte(), buf, pkt.sender());
        if (resp != null) {
            ctx.writeAndFlush(new DatagramPacket(resp, pkt.sender()));
        }
    }

    private ByteBuf dispatch(byte req, ByteBuf data, InetSocketAddress sender) {
        try {
            return switch (req) {
                case A2SProtocol.REQUEST_INFO -> infoResponse();
                case A2SProtocol.REQUEST_PLAYER -> playerResponse(data, sender);
                case A2SProtocol.REQUEST_RULES -> rulesResponse(data, sender);
                case A2SProtocol.REQUEST_CHALLENGE -> challengeResponse(sender);
                default -> null;
            };
        } catch (Exception ex) {
            log.at(Level.WARNING).log("A2S error: %s", ex.getMessage());
            return null;
        }
    }

    private ByteBuf challengeResponse(InetSocketAddress sender) {
        ByteBuf out = Unpooled.buffer(9);
        out.writeIntLE(A2SProtocol.PACKET_HEADER);
        out.writeByte(A2SProtocol.RESPONSE_CHALLENGE);
        out.writeIntLE(ChallengeManager.createChallenge(sender));
        return out;
    }

    private ByteBuf infoResponse() {
        ByteBuf out = Unpooled.buffer(256);
        out.writeIntLE(A2SProtocol.PACKET_HEADER);
        out.writeByte(A2SProtocol.RESPONSE_INFO);
        out.writeByte(PROTO_VER);

        var srv = HytaleServer.get();
        var universe = Universe.get();
        var defaultWorld = universe.getDefaultWorld();

        str(out, srv.getServerName());
        str(out, defaultWorld != null ? defaultWorld.getName() : "unknown");
        str(out, "hytale");
        str(out, "Hytale");

        out.writeShortLE(0);
        out.writeByte(universe.getPlayerCount());
        out.writeByte(srv.getConfig().getMaxPlayers());
        out.writeByte(0);
        out.writeByte(A2SProtocol.SERVER_TYPE_DEDICATED);
        out.writeByte(ENV);
        out.writeByte(0);
        out.writeByte(A2SProtocol.VAC_UNSECURED);

        str(out, ManifestUtil.getImplementationVersion());
        out.writeByte(A2SProtocol.GAMEPORT_FLAG);
        out.writeShortLE(gamePort);

        return out;
    }

    private ByteBuf playerResponse(ByteBuf in, InetSocketAddress sender) {
        if (in.readableBytes() < 4) return null;

        int token = in.readIntLE();
        if (!ChallengeManager.isValid(sender, token)) {
            return challengeResponse(sender);
        }

        ByteBuf out = Unpooled.buffer(128);
        out.writeIntLE(A2SProtocol.PACKET_HEADER);
        out.writeByte(A2SProtocol.RESPONSE_PLAYER);

        int idx = out.writerIndex();
        out.writeByte(0);

        int n = 0;
        for (var w : Universe.get().getWorlds().values()) {
            for (var p : w.getPlayerRefs()) {
                out.writeByte(n++);
                str(out, p.getUsername() + " (" + p.getUuid() + ")");
                out.writeIntLE(0);
                out.writeFloatLE(0f);
            }
        }
        out.setByte(idx, n);

        return out;
    }

    private ByteBuf rulesResponse(ByteBuf in, InetSocketAddress sender) {
        if (in.readableBytes() < 4) return null;

        int token = in.readIntLE();
        if (!ChallengeManager.isValid(sender, token)) {
            return challengeResponse(sender);
        }

        ByteBuf out = Unpooled.buffer(512);
        out.writeIntLE(A2SProtocol.PACKET_HEADER);
        out.writeByte(A2SProtocol.RESPONSE_RULES);

        int idx = out.writerIndex();
        out.writeShortLE(0);

        int n = 0;
        n += rule(out, "version", ManifestUtil.getImplementationVersion());
        n += rule(out, "revision", ManifestUtil.getImplementationRevisionId());
        n += rule(out, "patchline", ManifestUtil.getPatchline());
        n += rule(out, "protocol_version", String.valueOf(ProtocolSettings.PROTOCOL_VERSION));
        n += rule(out, "protocol_hash", ProtocolSettings.PROTOCOL_HASH);

        var dw = Universe.get().getDefaultWorld();
        if (dw != null) {
            n += rule(out, "default_world", dw.getName());
            n += rule(out, "default_world_tps", String.valueOf(dw.getTps()));
        }
        n += rule(out, "world_count", String.valueOf(Universe.get().getWorlds().size()));
        n += rule(out, "max_view_radius", String.valueOf(HytaleServer.get().getConfig().getMaxViewRadius()));

        long active = PluginManager.get().getPlugins().stream().filter(p -> p.isEnabled()).count();
        n += rule(out, "loaded_plugins", String.valueOf(active));

        out.setShortLE(idx, n);
        return out;
    }

    private int rule(ByteBuf buf, String k, String v) {
        str(buf, k);
        str(buf, v != null ? v : "");
        return 1;
    }

    private void str(ByteBuf buf, String s) {
        if (s != null) {
            buf.writeCharSequence(s, StandardCharsets.UTF_8);
        }
        buf.writeByte(0);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.at(Level.WARNING).log("A2S exception: %s", cause.getMessage());
    }
}
