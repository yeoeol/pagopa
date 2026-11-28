package com.commerce.pagopa.assistant.chat.application;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

/**
 * 스트림 생성 중인 USER 메시지가 삭제되면 해당 스트림에 중단 신호를 보낸다.
 * 신호는 인스턴스 메모리에만 있으므로 다른 인스턴스에서 삭제된 경우는 저장 시점 검사로 막는다.
 */
@Component
public class AssistantGenerationCancellation {

    private final Map<Long, Sinks.One<Boolean>> signals = new ConcurrentHashMap<>();

    public Mono<Boolean> register(Long userMessageId) {
        Sinks.One<Boolean> sink = Sinks.one();
        signals.put(userMessageId, sink);
        return sink.asMono();
    }

    public void unregister(Long userMessageId) {
        signals.remove(userMessageId);
    }

    public void cancelAfterCommit(Long userMessageId) {
        // 롤백된 삭제로 스트림을 끊지 않도록 커밋 이후에 신호를 보낸다
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            cancel(userMessageId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        cancel(userMessageId);
                    }
                }
        );
    }

    private void cancel(Long userMessageId) {
        Sinks.One<Boolean> sink = signals.remove(userMessageId);
        if (sink != null) {
            sink.tryEmitValue(Boolean.TRUE);
        }
    }
}
