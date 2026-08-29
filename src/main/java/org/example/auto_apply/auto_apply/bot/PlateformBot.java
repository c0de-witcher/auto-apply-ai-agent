package org.example.auto_apply.auto_apply.bot;

import org.example.auto_apply.model.PlateformCredential;

public interface PlateformBot {
    String getPlateformName();

    void applyJobs(PlateformCredential cred,String targetUrl);
    default void requestPause() {}
    default void requestResume() {}
    default void requestStop() {}
    default boolean isBotRunning() { return false; }
    default boolean isPaused() { return false; }
}
