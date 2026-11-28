package com.commerce.pagopa.assistant.chat.application;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import com.commerce.pagopa.assistant.chat.application.dto.request.AssistantMessageRequestDto;
import com.commerce.pagopa.assistant.chat.application.dto.response.AssistantHistoryMessageResponseDto;
import com.commerce.pagopa.assistant.chat.application.dto.response.AssistantStreamEventResponseDto;
import com.commerce.pagopa.assistant.chat.application.dto.response.GeneratedAnswerChunk;
import com.commerce.pagopa.assistant.chat.application.exception.AssistantGenerationCancelledException;
import com.commerce.pagopa.assistant.chat.application.exception.AssistantModelException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AssistantChatServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long CONVERSATION_ID = 10L;
    private static final Long USER_MESSAGE_ID = 100L;
    private static final Long ASSISTANT_MESSAGE_ID = 101L;
    private static final String QUESTION = "배송 언제 와요?";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private AssistantAnswerGenerator answerGenerator;
    private AssistantHistoryService historyService;
    private AssistantGenerationCancellation generationCancellation;
    private AssistantChatService chatService;

    @BeforeEach
    void setUp() {
        answerGenerator = mock(AssistantAnswerGenerator.class);
        historyService = mock(AssistantHistoryService.class);
        generationCancellation = new AssistantGenerationCancellation();
        chatService = new AssistantChatService(answerGenerator, historyService, generationCancellation);

        given(historyService.saveUserMessage(USER_ID, CONVERSATION_ID, QUESTION))
                .willReturn(historyMessage(USER_MESSAGE_ID, "USER"));
    }

    @Test
    @DisplayName("생성 중 USER 메시지가 삭제되면 모델 스트림을 끊고 답변을 저장하지 않은 채 cancelled 이벤트로 끝낸다")
    void chatStream_userMessageDeletedDuringStream_cancelsStream() {
        Sinks.Many<GeneratedAnswerChunk> modelStream = Sinks.many().unicast().onBackpressureBuffer();
        AtomicBoolean modelCancelled = new AtomicBoolean();
        given(answerGenerator.generateStream(CONVERSATION_ID, QUESTION))
                .willReturn(modelStream.asFlux().doOnCancel(() -> modelCancelled.set(true)));

        List<AssistantStreamEventResponseDto> events = new CopyOnWriteArrayList<>();
        chatService.chatStream(USER_ID, CONVERSATION_ID, new AssistantMessageRequestDto(QUESTION))
                .subscribe(events::add);

        modelStream.tryEmitNext(new GeneratedAnswerChunk("내일 ", 5L, 1L));
        generationCancellation.cancelAfterCommit(USER_MESSAGE_ID);
        modelStream.tryEmitNext(new GeneratedAnswerChunk("도착", 5L, 2L));

        assertThat(events)
                .extracting(AssistantStreamEventResponseDto::type)
                .containsExactly("started", "delta", "cancelled");
        assertThat(events.get(2).userMessageId()).isEqualTo(USER_MESSAGE_ID);
        assertThat(modelCancelled).isTrue();
        verify(historyService, never()).saveAssistantMessageIfUserMessageExists(any(), any(), any());
        verify(historyService, never()).markGenerationFailed(any());
    }

    @Test
    @DisplayName("저장 시점에 USER 메시지 삭제가 확인되면 failed가 아니라 cancelled 이벤트로 끝낸다")
    void chatStream_userMessageDeletedBeforeSave_emitsCancelled() {
        given(answerGenerator.generateStream(CONVERSATION_ID, QUESTION))
                .willReturn(Flux.just(new GeneratedAnswerChunk("내일 도착", 5L, 2L)));
        given(historyService.saveAssistantMessageIfUserMessageExists(eq(CONVERSATION_ID), eq(USER_MESSAGE_ID), any()))
                .willThrow(new AssistantGenerationCancelledException(USER_MESSAGE_ID));

        List<AssistantStreamEventResponseDto> events = chatService
                .chatStream(USER_ID, CONVERSATION_ID, new AssistantMessageRequestDto(QUESTION))
                .collectList()
                .block(TIMEOUT);

        assertThat(events)
                .extracting(AssistantStreamEventResponseDto::type)
                .containsExactly("started", "delta", "cancelled");
        verify(historyService, never()).markGenerationFailed(any());
    }

    @Test
    @DisplayName("USER 메시지가 유지되면 답변을 저장하고 completed 이벤트로 끝낸다")
    void chatStream_userMessageKept_emitsCompleted() {
        given(answerGenerator.generateStream(CONVERSATION_ID, QUESTION))
                .willReturn(Flux.just(new GeneratedAnswerChunk("내일 도착", 5L, 2L)));
        given(historyService.saveAssistantMessageIfUserMessageExists(eq(CONVERSATION_ID), eq(USER_MESSAGE_ID), any()))
                .willReturn(historyMessage(ASSISTANT_MESSAGE_ID, "ASSISTANT"));

        List<AssistantStreamEventResponseDto> events = chatService
                .chatStream(USER_ID, CONVERSATION_ID, new AssistantMessageRequestDto(QUESTION))
                .collectList()
                .block(TIMEOUT);

        assertThat(events)
                .extracting(AssistantStreamEventResponseDto::type)
                .containsExactly("started", "delta", "completed");
        assertThat(events.get(2).assistantMessageId()).isEqualTo(ASSISTANT_MESSAGE_ID);
    }

    @Test
    @DisplayName("모델 오류면 USER 메시지를 실패 처리하고 failed 이벤트로 끝낸다")
    void chatStream_modelError_emitsFailed() {
        given(answerGenerator.generateStream(CONVERSATION_ID, QUESTION))
                .willReturn(Flux.error(new AssistantModelException("모델 오류")));

        List<AssistantStreamEventResponseDto> events = chatService
                .chatStream(USER_ID, CONVERSATION_ID, new AssistantMessageRequestDto(QUESTION))
                .collectList()
                .block(TIMEOUT);

        assertThat(events)
                .extracting(AssistantStreamEventResponseDto::type)
                .containsExactly("started", "failed");
        verify(historyService).markGenerationFailed(USER_MESSAGE_ID);
    }

    private AssistantHistoryMessageResponseDto historyMessage(Long messageId, String role) {
        return new AssistantHistoryMessageResponseDto(
                CONVERSATION_ID,
                messageId,
                role,
                "내용",
                5L,
                2L,
                null
        );
    }
}
