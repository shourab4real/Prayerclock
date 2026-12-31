package home.prayerclock;

import java.util.*;

/** All the cameras, and which of them should fill the screen now. Used from one thread only. */
final class Center {
  interface Stage { void shown(List<Feed> feeds, Feed opened); void later(long ms); }

  static long STAY = 15_000; // a camera stays on the screen at least this long, also when its video is shorter
  static final long EMPTY = 8_000; // but not when no picture came at all
  private final Map<Integer, Long> since = new HashMap<>(); // when each camera on the screen last began to see something

  final List<Feed> feeds = new ArrayList<>();
  /** However often a camera sees something, it comes up by itself at most this many times in ten minutes, so a tree in the wind cannot take over the screen. */
  static final int OFTEN = 3;
  static long LATELY = 600_000;
  private final Map<Integer, ArrayDeque<Long>> came = new HashMap<>();
  private boolean tooOften(Feed f) {
    if (opened != null || covered || shown.contains(f) || !(pop.equals("always") || pop.equals("day") && !night)) return false;
    ArrayDeque<Long> l = came.computeIfAbsent(f.id, k -> new ArrayDeque<>());
    long now = System.currentTimeMillis();
    while (!l.isEmpty() && now - l.peek() > LATELY) l.poll();
    if (l.size() >= OFTEN) { f.wrote("motion again, but it was on the screen " + OFTEN + " times just now"); return true; }
    l.add(now);
    return false;
  }
  private final Set<Integer> closed = new HashSet<>(); // closed by hand while still moving
  private final Stage stage;
  private List<Feed> shown = new ArrayList<>();
  private Feed opened;
  private String pop = "always";
  private boolean night, covered, byHand;

  Center(Stage s) { stage = s; }

  void set(List<Feed> list, String pop) {
    clear();
    feeds.addAll(list);
    this.pop = pop;
    sort();
  }
  void clear() { for (Feed f : feeds) f.stop(); feeds.clear(); closed.clear(); since.clear(); opened = null; sort(); }
  /** Time has passed. */
  void tick() { sort(); }
  void pop(String p) { pop = p; sort(); }
  void night(boolean on) { night = on; sort(); }
  void covered(boolean on) { covered = on; sort(); }
  void open(int id) { for (Feed f : feeds) if (f.id == id) opened = f; sort(); }
  void close() { for (Feed f : feeds) if (f.look == Feed.Look.moving) closed.add(f.id); for (Feed f : feeds) f.watch(false, false); since.clear(); opened = null; sort(); }
  void changed(Feed f) { if (f.look != Feed.Look.moving) closed.remove(f.id); else if (!closed.contains(f.id) && tooOften(f)) closed.add(f.id); else if (!closed.contains(f.id)) since.put(f.id, System.currentTimeMillis()); sort(); }
  void run(boolean on) { if (!on) { opened = null; since.clear(); } for (Feed f : feeds) if (on) f.start(); else f.stop(); sort(); }

  private void sort() {
    List<Feed> want = new ArrayList<>();
    long now = System.currentTimeMillis(), next = Long.MAX_VALUE;
    if (opened != null) want.add(opened);
    else if (!covered && (pop.equals("always") || pop.equals("day") && !night))
      for (Feed f : feeds) if (stays(f, now)) { want.add(f); if (f.look != Feed.Look.moving && f.eye == null) next = Math.min(next, since.get(f.id) + (f.seen >= since.get(f.id) ? STAY : EMPTY) - now); }
    if (next != Long.MAX_VALUE) stage.later(Math.max(50, next + 20));
    boolean same = want.equals(shown);
    shown = want;
    if (!same || opened != null || byHand) stage.shown(want, opened);
    byHand = opened != null;
  }

  private boolean stays(Feed f, long now) {
    if (closed.contains(f.id)) return false;
    if (f.look == Feed.Look.moving) return true;
    if (f.eye != null) return f.watching(); // its live video says itself when it is enough
    Long s = since.get(f.id);
    if (s != null && now - s < (f.seen >= s ? STAY : EMPTY)) return true;
    since.remove(f.id);
    return false;
  }

  /** Only cameras on the home network. */
  static boolean home(String url) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("rtsp://(\\d{1,3})\\.(\\d{1,3})\\.\\d{1,3}\\.\\d{1,3}(:\\d{1,5})?(/\\S*)?").matcher(url);
    return m.matches() && Net.homeAddress(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
  }
}
