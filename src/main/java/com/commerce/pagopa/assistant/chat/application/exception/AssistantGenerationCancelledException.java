package com.commerce.pagopa.assistant.chat.application.exception;

public class AssistantGenerationCancelledException extends RuntimeException {

    public AssistantGenerationCancelledException(Long userMessageId) {
        super("생성 중 USER 메시지가 삭제되었습니다. userMessageId=" + userMessageId);
    }
}
