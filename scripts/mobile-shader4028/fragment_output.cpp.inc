// SPUDZWARE: lower only SPIRV-Cross's canonical OIT coefficient-copy loops.
// GLES requires constant indices for fragment output arrays. Copy every scalar
// to its original attachment/component; never redirect output to attachment zero.
static std::string lower_fragment_output_copies(const std::string& source) {
    static const std::regex loop(
        R"(for\s*\(\s*int\s+([A-Za-z_][A-Za-z_0-9]*)\s*=\s*0\s*;\s*\1\s*<\s*([1-8])\s*;\s*\1\s*\+\+\s*\)\s*\{\s*for\s*\(\s*int\s+([A-Za-z_][A-Za-z_0-9]*)\s*=\s*0\s*;\s*\3\s*<\s*4\s*;\s*\3\s*\+\+\s*\)\s*\{\s*([A-Za-z_][A-Za-z_0-9]*)\s*\[\s*\1\s*\]\s*\[\s*\3\s*\]\s*=\s*([A-Za-z_][A-Za-z_0-9]*)\s*\[\s*\(\s*\1\s*\*\s*4\s*\)\s*\+\s*\3\s*\]\s*;\s*\}\s*\})");
    std::string result;
    size_t cursor = 0;
    for (std::sregex_iterator it(source.begin(), source.end(), loop), end; it != end; ++it) {
        const std::smatch& match = *it;
        const unsigned count = static_cast<unsigned>(match.str(2)[0] - '0');
        const std::string output = match.str(4), coefficients = match.str(5);
        // Only lower a matching, explicitly located vec4 output with the exact
        // fixed array dimensions. Other loops, stages and shader shapes are left
        // alone and retain the normal compiler's validation/error reporting.
        const std::regex output_declaration(
            "(^|\\n)\\s*layout\\s*\\(\\s*location\\s*=\\s*[0-9]+\\s*\\)\\s*out\\s+(?:(?:highp|mediump|lowp)\\s+)?vec4\\s+" +
            output + "\\s*\\[\\s*" + std::to_string(count) + "\\s*\\]\\s*;");
        const std::regex coefficients_declaration(
            "(^|[\\n;{}])\\s*(?:(?:highp|mediump|lowp)\\s+)?float\\s+" + coefficients +
            "\\s*\\[\\s*" + std::to_string(count * 4) + "\\s*\\]\\s*;");
        if (!std::regex_search(source, output_declaration) ||
            !std::regex_search(source, coefficients_declaration)) continue;
        const size_t position = static_cast<size_t>(match.position());
        result.append(source, cursor, position - cursor);
        result += "{\n";
        for (unsigned attachment = 0; attachment < count; ++attachment) {
            for (unsigned component = 0; component < 4; ++component) {
                result += output + "[" + std::to_string(attachment) + "][" +
                          std::to_string(component) + "] = " + coefficients + "[" +
                          std::to_string(attachment * 4 + component) + "];\n";
            }
        }
        result += "}";
        cursor = position + static_cast<size_t>(match.length());
    }
    if (cursor == 0) return source;
    result.append(source, cursor, source.size() - cursor);
    return result;
}
