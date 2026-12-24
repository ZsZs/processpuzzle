package com.processpuzzle.chat.conversation.usecases.outbound;

/**
 * What the host application knows about a subject that access decisions need. Each part may be null: not
 * every kind of subject has an owner or a state, and not every host names its subjects.
 *
 * @param owner the owner's subject in the identity provider
 * @param state the subject's current state, for STATE_BOUND chats
 * @param label what the subject is called in the chat, the title of a new conversation about it
 */
public record SubjectInfo(String owner, String state, String label) {

    public SubjectInfo(String owner, String state) {
        this(owner, state, null);
    }
}
