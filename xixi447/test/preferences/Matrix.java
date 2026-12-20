// SPDX-License-Identifier: AGPL-3.0-only
package io.xixi.go447.local;

import java.util.*;
import static io.xixi.go447.local.BowlJson.*;

/** Fictional drinks and toys. Run with node xixi447/test/preferences/trace.cjs. */
public final class Matrix {
    static String id() { return UUID.randomUUID().toString(); }
    static final String SID = id(), ASK = "我喜欢什么？", OLD = "我喜欢雾铃茶。",
        KEEP = "我喜欢纸鲸球。", OTHER = "我喜欢云朵茶。",
        FIX = "我不喜欢雾铃茶了，现在喜欢星棉茶。", BACK = "我又改回喝雾铃茶了。",
        NEXT = "我不喜欢星棉茶了，改喝月舟茶。", STALE = "你喜欢雾铃茶。",
        BALL = "我不喜欢纸鲸球了，改为喜欢彩虹球。";
    static MemoryPack pack(String... facts) {
        List<MemoryPack.Entry> entries = new ArrayList<>();
        for (String text : facts)
            entries.add(new MemoryPack.Entry("f" + entries.size(), "fact", "2001-02-03", text));
        return new MemoryPack("虚构的云端游乐园", entries);
    }
    static final MemoryPack BOOK = pack(OLD, KEEP, OTHER);
    static final MemoryVault VAULT = new MemoryVault(BOOK);
    static final List<String> failures = new ArrayList<>();
    static int checks;

    static void check(String name, boolean pass) {
        checks++;
        if (!pass) failures.add(name);
    }
    static Map<String, Object> row(long seq, String text, String answer) throws Exception {
        Map<String, Object> r = map("sessionId", SID, "requestId", id(), "grantId", id(),
            "hostSessionId", id(), "userMessageId", id(), "assistantMessageId", id(),
            "seq", seq, "input", text, "text", answer, "state", "completed", "issue", "",
            "inputSha256", DailyInbox.hash(text), "finish", "stop", "calls", 1, "saves", 1,
            "submits", 1, "model", DailyInbox.MODEL, "source", DailyInbox.SOURCE,
            "runtime", DailyInbox.RUNTIME, "hostVerified", false, "modelVerified", false,
            "answerSha16", DailyInbox.hash(answer).substring(0, 16));
        DailyInbox.checkSaved(r);
        return r;
    }
    static Map<String, Object> turn(String text) {
        return map("requestId", id(), "text", text, "answer", "收到。");
    }
    static String select(String text, List<Object> history, List<Map<String, Object>> rows) throws Exception {
        return MemorySearch.select(BOOK, text, history, rows, MemorySearch.LIMIT, VAULT, SID, null);
    }
    static void search() throws Exception {
        var fix = row(3, FIX, "收到。");
        var back = row(5, BACK, "收到。");
        String broad = select(ASK, List.of(), List.of(fix));
        check("prior replaces fact", broad.contains(FIX) && !broad.contains(OLD));
        check("unrelated fact", broad.contains(KEEP));
        check("same category", broad.contains(OTHER));
        check("current", !select(FIX, List.of(), List.of()).contains(OLD));
        check("recent", !select(ASK, List.of(turn(FIX)), List.of()).contains(OLD));
        check("topic", select("我喜欢纸鲸球吗？", List.of(), List.of(fix)).contains(KEEP));
        String chain = select(ASK, List.of(), List.of(row(4, NEXT, "好。"), fix));
        check("chain", chain.contains(NEXT) && !chain.contains(OLD) && !chain.contains(FIX));
        String restored = select(ASK, List.of(), List.of(back, fix));
        check("reverse sequence", restored.contains(BACK) && !restored.contains(FIX) && !restored.contains(OLD));
        String independent = select(ASK, List.of(), List.of(row(4, BALL, "好。"), fix));
        check("two changes", independent.contains(FIX) && independent.contains(BALL) && !independent.contains(KEEP));
        String mixed = select(ASK, List.of(turn(BALL)), List.of(fix));
        check("prior and recent", mixed.contains(FIX) && !mixed.contains(OLD) && !mixed.contains(KEEP));
        String earlier = select(ASK, List.of(), List.of(row(1, "这是什么？", STALE), fix));
        check("old answer", !earlier.contains(STALE) && earlier.contains(KEEP));
        check("answer cannot correct", select(ASK, List.of(), List.of(row(2, "看看。", FIX))).contains(OLD));
        String later = "我喜欢喝雾铃茶！";
        check("newer claim", select(ASK, List.of(), List.of(row(6, later, "好。"), fix)).contains(later));
        var many = new ArrayList<Map<String, Object>>();
        for (int i = 1; i <= 70; i++) many.add(row(i, FIX, "好。"));
        String repeated = select(ASK, List.of(), many);
        check("rank after filtering", repeated.contains(FIX) && repeated.contains(OTHER) && repeated.contains(KEEP));
        check("no stale link", !select("我喜欢雾铃茶吗？", List.of(),
            List.of(fix, row(5, NEXT, "好。"))).contains(FIX));
        String protectedText = "我喜欢雾铃茶做的模型。";
        check("substring", select(ASK, List.of(), List.of(fix, row(2, protectedText, "好。"))).contains(protectedText));
        var picked = new ArrayList<MemoryPack.Entry>();
        MemorySearch.select(BOOK, ASK, List.of(), List.of(fix), MemorySearch.LIMIT, VAULT, SID, picked);
        check("picked only visible", !picked.contains(BOOK.entries.get(0)) && picked.contains(BOOK.entries.get(1)));
        var invalid = row(1, FIX, "好。");
        invalid.put("sessionId", id());
        check("other session", select(ASK, List.of(), List.of(invalid)).contains(OLD));
        invalid.put("sessionId", SID);
        invalid.put("state", "pending");
        check("pending", select(ASK, List.of(), List.of(invalid)).contains(OLD));
        MemoryVault denied = new MemoryVault(BOOK);
        denied.source = (s, r, n, h) -> -1;
        check("no source", MemorySearch.select(BOOK, ASK, List.of(), List.of(fix),
            MemorySearch.LIMIT, denied, SID, null).contains(OLD));
        for (String text : List.of("本人不再喜欢喝雾铃茶，改喝星棉茶！",
                "更正一下，我不喜欢雾铃茶，换成星棉茶。", "我不喜欢雾铃茶,但我更喜欢星棉茶")) {
            String selected = select(ASK, List.of(), List.of(row(2, text, "好。")));
            check("pair " + checks, selected.contains(text) && !selected.contains(OLD) && selected.contains(KEEP));
        }
        for (String text : List.of("我不喜欢雾铃茶。", "我不喜欢雾铃茶，喜欢星棉茶吗？",
                "如果我不喜欢雾铃茶，喜欢星棉茶。", "他说我不喜欢雾铃茶，喜欢星棉茶。",
                "我不喜欢雾铃茶，喜欢纸鲸球。", "我不喜欢雾铃茶，喜欢雾铃茶。",
                "我不喜欢雾铃茶，可能喜欢星棉茶。", "我不喜欢雾铃茶，喜欢星棉茶和云朵茶。",
                "我不喜欢雾铃茶，喜欢" + "纸".repeat(130) + "茶。", "我改回喝雾铃茶了吗？")) {
            check("uncertain " + checks, select(ASK, List.of(), List.of(row(2, text, "好。"))).contains(OLD));
        }
    }

    static final class Inbox {
        final DailyJournal journal = new DailyJournal();
        final DailyLink link;
        long sequence;
        final DailyInbox box = new DailyInbox(journal, s -> sequence, s -> 100, () -> true, () -> 1, () -> 1);
        Inbox(boolean alternate) throws Exception {
            link = new DailyLink(alternate);
            box.attachMemory(VAULT);
            box.status(SID);
            // Supply only the link. Production receive, take, response and JSON encoding run unchanged.
            var field = DailyInbox.class.getDeclaredField("current");
            field.setAccessible(true);
            field.set(box, link);
            box.bound(link, false);
        }
        Map<String, Object> send(String text, String answer) throws Exception {
            String request = id();
            box.receive(SID, ++sequence, request, text);
            var frame = box.take(link);
            if (frame == null) throw new AssertionError("missing frame");
            check("outbound digest", MemoryPack.sha(bytes(frame)).equals(journal.saved.get(request).get("requestSha256")));
            var reply = map("v", 1, "sessionId", SID, "requestId", request, "host", "go-daily",
                "provider", link.argon ? Argon.PROVIDER : Target211.PROVIDER,
                "model", link.argon ? Argon.MODEL : DailyInbox.MODEL, "runtime", DailyInbox.RUNTIME,
                "hostVerified", false, "modelVerified", false, "state", "completed",
                "hostSessionId", id(), "userMessageId", id(), "assistantMessageId", id(),
                "text", answer, "finish", "stop", "inputSha256", DailyInbox.hash(text), "calls", 1);
            if (link.argon) reply.putAll(map("declared", Argon.MODEL, "level", Argon.LEVEL));
            box.response(link, request, reply);
            return parse(bytes(frame));
        }
        void exercise() throws Exception {
            send("窗前有朵云。", "好。");
            send(OLD, "好。");
            send(KEEP, "好。");
            send("还有呢？", STALE);
            send("我喜欢雾铃茶吗？", "先想想。");
            String before = json(journal.saved);
            var fresh = send(FIX, "收到。");
            check("journal preserved", before.contains(OLD) && json(journal.saved).contains(OLD));
            var next = send(ASK, "好。");
            var back = send(BACK, "收到。");
            var last = send(ASK, "好。");
            System.out.println(json(map("alternate", link.argon, "frames", List.of(fresh, next, back, last))));
        }
    }

    public static void main(String[] args) throws Exception {
        search();
        new Inbox(false).exercise();
        new Inbox(true).exercise();
        System.out.println(json(map("checks", checks, "failures", failures)));
    }
}
