package devPilot.backend.services;

import java.util.List;

import devPilot.backend.dto.Dtos.Source;

/** Receives an answer while it is being written. */
public interface AnswerListener {
    /** Says what a deep answer is doing, such as opening a file. */
    void onStep(String text);

    void onSources(List<Source> sources);

    /** Returning false stops the answer. */
    boolean onText(String text);
}
