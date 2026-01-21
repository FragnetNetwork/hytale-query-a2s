package com.fragnet.hytale.query.server;

import com.hypixel.hytale.logger.HytaleLogger;
import com.fragnet.hytale.query.protocol.A2SPacketHandler;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelOption;
import io.netty.channel.IoEventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioDatagramChannel;

public final class A2SQueryServer {

    private final int bindPort;
    private final HytaleLogger log;

    private IoEventLoopGroup eventLoop;
    private Channel udpChannel;

    public A2SQueryServer(int bindPort, HytaleLogger log) {
        this.bindPort = bindPort;
        this.log = log;
    }

    public void start() throws InterruptedException {
        eventLoop = new MultiThreadIoEventLoopGroup(1, this::createDaemonThread, NioIoHandler.newFactory());

        udpChannel = new Bootstrap()
                .group(eventLoop)
                .channel(NioDatagramChannel.class)
                .option(ChannelOption.SO_REUSEADDR, true)
                .handler(new A2SPacketHandler(log))
                .bind(bindPort)
                .sync()
                .channel();
    }

    public void stop() {
        if (udpChannel != null) {
            udpChannel.close().syncUninterruptibly();
        }
        if (eventLoop != null) {
            eventLoop.shutdownGracefully().syncUninterruptibly();
        }
    }

    private Thread createDaemonThread(Runnable task) {
        Thread t = new Thread(task, "A2S-UDP");
        t.setDaemon(true);
        return t;
    }
}
