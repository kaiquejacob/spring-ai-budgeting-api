export const state = {
    accountSession: null,
    sessionId: null,
    busy: false,
    pendingProposal: null,
    pendingDraft: null,
    conversationSession: new AbortController(),
    recording: null,
    selectedAttachment: null
};

export function sessionChanged(nextSessionId) {
    return Boolean(
        state.sessionId && state.sessionId !== nextSessionId
    );
}

export function resetConversationState() {
    state.conversationSession.abort();
    state.conversationSession = new AbortController();
    state.sessionId = null;
    state.pendingProposal = null;
    state.pendingDraft = null;
    state.selectedAttachment = null;
}
