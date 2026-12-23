package com.example.signupbackend.builder;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Keep the same stop signal while recording steps and while waiting for a provider response. */
@FunctionalInterface
interface BuilderProgress extends Consumer<String> {
    default CompletableFuture<Void> stopped() { return null; }

    @Override
    default BuilderProgress andThen(Consumer<? super String> next) {
        return watching(stopped(), Consumer.super.andThen(next));
    }

    static BuilderProgress watching(CompletableFuture<Void> signal, Consumer<String> output) {
        return new BuilderProgress() {
            public CompletableFuture<Void> stopped() { return signal; }

            public void accept(String message) {
                if (signal != null && signal.isDone()) throw new CancellationException();
                output.accept(message);
            }
        };
    }
}
