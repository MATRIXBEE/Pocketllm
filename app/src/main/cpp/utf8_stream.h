#pragma once

#include <string>

namespace pocketllm {

// Token pieces produced by llama_token_to_piece are raw bytes. A single Unicode
// code point (for example an emoji or a Devanagari conjunct) is often split
// across two or more tokens, so a piece may end in the middle of a UTF-8
// sequence. Utf8Stream buffers bytes and only releases complete, valid UTF-8.
// Invalid bytes are replaced with U+FFFD so Kotlin always receives valid text.
class Utf8Stream {
public:
    // Append bytes and return the longest valid UTF-8 prefix that is ready.
    std::string push(const std::string& bytes);

    // Release whatever is left (an incomplete trailing sequence becomes U+FFFD).
    std::string flush();

    void reset() { pending_.clear(); }

    size_t pendingBytes() const { return pending_.size(); }

private:
    std::string pending_;
};

// Length of the UTF-8 sequence introduced by lead byte c, or 0 if c cannot start one.
int utf8SequenceLength(unsigned char c);

// Returns a copy of s in which every invalid UTF-8 sequence is replaced by U+FFFD.
std::string sanitizeUtf8(const std::string& s);

}  // namespace pocketllm
