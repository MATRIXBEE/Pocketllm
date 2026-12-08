#include "utf8_stream.h"

namespace pocketllm {

namespace {
const char kReplacement[] = "\xEF\xBF\xBD";  // U+FFFD

bool isContinuation(unsigned char c) { return (c & 0xC0) == 0x80; }

// Validates the sequence at s[i..i+len). Rejects overlong forms, surrogates and > U+10FFFF.
bool validSequence(const std::string& s, size_t i, int len) {
    const auto b0 = static_cast<unsigned char>(s[i]);
    for (int k = 1; k < len; ++k) {
        if (!isContinuation(static_cast<unsigned char>(s[i + k]))) return false;
    }
    if (len == 2) return b0 >= 0xC2;
    const auto b1 = static_cast<unsigned char>(s[i + 1]);
    if (len == 3) {
        if (b0 == 0xE0 && b1 < 0xA0) return false;   // overlong
        if (b0 == 0xED && b1 >= 0xA0) return false;  // UTF-16 surrogates
        return true;
    }
    if (len == 4) {
        if (b0 == 0xF0 && b1 < 0x90) return false;   // overlong
        if (b0 == 0xF4 && b1 >= 0x90) return false;  // > U+10FFFF
        return b0 <= 0xF4;
    }
    return true;
}

// True if s[i..end) is a prefix that could still become a valid sequence.
bool viablePrefix(const std::string& s, size_t i, int len) {
    const auto b0 = static_cast<unsigned char>(s[i]);
    const size_t have = s.size() - i;
    for (size_t k = 1; k < have; ++k) {
        if (!isContinuation(static_cast<unsigned char>(s[i + k]))) return false;
    }
    if (have >= 2) {
        const auto b1 = static_cast<unsigned char>(s[i + 1]);
        if (len == 3 && b0 == 0xE0 && b1 < 0xA0) return false;
        if (len == 3 && b0 == 0xED && b1 >= 0xA0) return false;
        if (len == 4 && b0 == 0xF0 && b1 < 0x90) return false;
        if (len == 4 && b0 == 0xF4 && b1 >= 0x90) return false;
    }
    if (len == 2 && b0 < 0xC2) return false;
    if (len == 4 && b0 > 0xF4) return false;
    return true;
}
}  // namespace

int utf8SequenceLength(unsigned char c) {
    if (c < 0x80) return 1;
    if ((c & 0xE0) == 0xC0) return 2;
    if ((c & 0xF0) == 0xE0) return 3;
    if ((c & 0xF8) == 0xF0) return 4;
    return 0;
}

std::string Utf8Stream::push(const std::string& bytes) {
    pending_ += bytes;
    std::string out;
    out.reserve(pending_.size());
    size_t i = 0;
    while (i < pending_.size()) {
        const auto c = static_cast<unsigned char>(pending_[i]);
        const int len = utf8SequenceLength(c);
        if (len == 0) {
            out += kReplacement;
            ++i;
            continue;
        }
        if (i + static_cast<size_t>(len) > pending_.size()) {
            // Incomplete tail: keep it if it can still complete, otherwise replace the lead byte.
            if (viablePrefix(pending_, i, len)) break;
            out += kReplacement;
            ++i;
            continue;
        }
        if (validSequence(pending_, i, len)) {
            out.append(pending_, i, static_cast<size_t>(len));
            i += static_cast<size_t>(len);
        } else {
            out += kReplacement;
            ++i;
        }
    }
    pending_.erase(0, i);
    return out;
}

std::string Utf8Stream::flush() {
    std::string out;
    if (!pending_.empty()) {
        out = kReplacement;
        pending_.clear();
    }
    return out;
}

std::string sanitizeUtf8(const std::string& s) {
    Utf8Stream stream;
    std::string out = stream.push(s);
    out += stream.flush();
    return out;
}

}  // namespace pocketllm
