package home.prayerclock;

import java.util.*;

/** All the cameras, and which of them should fill the screen now. Used from one thread only. */
final class Center {
  interface Stage { void shown(List<Feed> feeds, Feed opened); }

  final List<Feed> feeds = new ArrayList<>();
  private final Set<Integer> closed = new HashSet<>(); // closed by hand while still moving
  private final Stage stage;
  private List<Feed> shown = new ArrayList<>();
  private Feed opened;
  private String pop = "always";
  private boolean night, covered;

  Center(Stage s) { stage = s; }

  void set(List<Feed> list, String pop) {
    clear();
    feeds.addAll(list);
    this.pop = pop;
    sort();
  }
  void clear() { for (Feed f : feeds) f.stop(); feeds.clear(); closed.clear(); opened = null; sort(); }
  void pop(String p) { pop = p; sort(); }
  void night(boolean on) { night = on; sort(); }
  void covered(boolean on) { covered = on; sort(); }
  void open(int id) { for (Feed f : feeds) if (f.id == id) opened = f; sort(); }
  void close() { for (Feed f : feeds) if (f.look == Feed.Look.moving) closed.add(f.id); opened = null; sort(); }
  void changed(Feed f) { if (f.look != Feed.Look.moving) closed.remove(f.id); sort(); }
  void run(boolean on) { if (!on) opened = null; for (Feed f : feeds) if (on) f.start(); else f.stop(); sort(); }

  private void sort() {
    List<Feed> want = new ArrayList<>();
    if (opened != null) want.add(opened);
    else if (!covered && (pop.equals("always") || pop.equals("day") && !night))
      for (Feed f : feeds) if (f.look == Feed.Look.moving && !closed.contains(f.id)) want.add(f);
    boolean same = want.equals(shown);
    shown = want;
    if (!same || opened != null) stage.shown(want, opened);
  }

  /** Only cameras on the home network. */
  static boolean home(String url) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("rtsp://(\\d{1,3})\\.(\\d{1,3})\\.\\d{1,3}\\.\\d{1,3}(:\\d{1,5})?(/\\S*)?").matcher(url);
    return m.matches() && Net.homeAddress(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
  }
}
