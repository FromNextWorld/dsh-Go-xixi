// SPDX-License-Identifier: AGPL-3.0-only
package io.xixi.go447.local;

import java.security.KeyPair;
import java.util.*;

// Test classpath only. No files, real account, phone or transport.
final class MemoryVault {
    interface Source { long date(String sid, String id, long seq, String digest); }
    static final class State {
        final MemoryPack pack;
        final boolean enabled = true;
        State(MemoryPack p) { pack = p; }
    }
    final State state;
    Source source = (sid, id, seq, digest) -> seq * 86_400_000L;
    MemoryVault(MemoryPack p) { state = new State(p); }
    State active(String sid) { return state; }
    State verify(String sid) { return state; }
    void forget() {}
    byte[] publicKey(String sid) { throw new AssertionError(); }
    void install(String sid, byte[] data) { throw new AssertionError(); }
    void toggle(String sid, boolean enabled) { throw new AssertionError(); }
}

final class DailyJournal {
    static final int OLD = 1, MEM = 2, NEW = 3;
    final Map<String, Map<String, Object>> saved = new HashMap<>();
    List<String> names(String session, int era) { return List.of(); }
    Map<String, Object> read(String session, String id, int... era) { throw new AssertionError(); }
    void write(String session, String id, Map<String, Object> row) {
        saved.put(id, new LinkedHashMap<>(row));
    }
}

final class DailyLink {
    final String grant = UUID.randomUUID().toString(), pin = "", fingerprint = "";
    final long mark = 0, until = 100;
    final boolean argon;
    DailyLink(boolean alternate) { argon = alternate; }
    DailyLink(DailyInbox box, KeyPair phone, String session, String id, long n,
              long end, String peer, int port, Account.Epoch selected) { throw new AssertionError(); }
    boolean live() { return true; }
    boolean allowed() { return true; }
    boolean expired() { return false; }
    void start() { throw new AssertionError(); }
    void stop(boolean remove) { throw new AssertionError(); }
}

final class Account {
    static final class Epoch {
        long until;
        boolean argon;
        boolean live() { return false; }
        String pin() { throw new AssertionError(); }
    }
    static Epoch current() { throw new AssertionError(); }
    static Epoch approve(String key, long n, boolean a, boolean b, boolean c) { throw new AssertionError(); }
    static void forget(Epoch epoch) { throw new AssertionError(); }
}

final class RuntimeLock { static final String ARGON = "", BOOT = "", HOST = "", DNS = ""; }
final class ScreenGo {
    static String project(MemoryPack p, String s) { throw new AssertionError(); }
}
