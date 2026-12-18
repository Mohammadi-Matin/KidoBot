package app.karatekido.bot.core;

/** Receives one human-readable line per tap and per notable planner event (for the shareable trace). */
public interface TraceSink {
    void line(String text);
}
