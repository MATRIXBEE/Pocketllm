package com.pocketllm.app.inference

class NotYetImplementedException(stage: String) : UnsupportedOperationException(
    "PocketLLM inference stage '$stage' arrives in Milestone 2 with real llama.cpp integration."
)
