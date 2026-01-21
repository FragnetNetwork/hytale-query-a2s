package com.fragnet.hytale.query.protocol;

import java.net.InetSocketAddress;

public final class ChallengeManager {

    private static final int SEED = generateSeed();
    private static final long BUCKET_MS = 30_000L;
    private static final int VALIDITY_BUCKETS = 3;

    private ChallengeManager() {}

    private static int generateSeed() {
        return (int) (System.nanoTime() ^ System.currentTimeMillis());
    }

    public static int createChallenge(InetSocketAddress remote) {
        return computeToken(remote, currentBucket());
    }

    public static boolean isValid(InetSocketAddress remote, int token) {
        long bucket = currentBucket();
        for (int i = 0; i < VALIDITY_BUCKETS; i++) {
            if (computeToken(remote, bucket - i) == token) {
                return true;
            }
        }
        return false;
    }

    private static int computeToken(InetSocketAddress addr, long bucket) {
        byte[] ip = addr.getAddress().getAddress();
        int hash = 17;
        for (byte b : ip) {
            hash = hash * 31 + b;
        }
        return SEED ^ (int) bucket ^ hash ^ addr.getPort();
    }

    private static long currentBucket() {
        return System.currentTimeMillis() / BUCKET_MS;
    }
}
