package app.karatekido.bot.platform;

/** Result callback for a calibration screenshot. Invoked on the engine thread. */
public interface DebugFrameListener {
    void onResult(boolean ok, String message);
}
