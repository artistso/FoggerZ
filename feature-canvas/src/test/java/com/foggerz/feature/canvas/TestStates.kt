package com.foggerz.feature.canvas

import com.foggerz.core.model.ProjectPaper
import com.foggerz.core.model.ProjectTemplates

/**
 * A studio on a 24-frame, 1280×720 project (the pre-InkFrame default).
 * The InkFrame default is Classic sketch: 1024×768 with ONE frame, so
 * tests that scrub or play need frames to move through.
 */
fun longState(frames: Int = 24): StudioState = StudioState().apply {
    replaceProject(ProjectTemplates.createCustom("Test", 1280, 720, 12, frames, ProjectPaper.WHITE))
    sessionLog.clear()
}
