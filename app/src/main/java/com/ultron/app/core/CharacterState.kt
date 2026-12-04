package com.ultron.app.core

/** What ULTRON is doing or feeling right now. Each state has its own animation. No lip-sync. */
enum class CharacterState(val label: String) {
    IDLE("Idle"), LISTENING("Listening"), THINKING("Thinking"), GREETING("Greeting"), HAPPY("Happy"),
    EXPLAINING("Explaining"), SUPPORTIVE("Supportive"), CONFIDENT("Confident"), SUCCESS("Success"),
    ERROR("Error"), WORKING("Working"),
}
