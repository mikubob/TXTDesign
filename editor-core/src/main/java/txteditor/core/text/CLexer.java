package txteditor.core.text;

/** C：预处理行、C 关键字、类型名。 */
class CLexer extends CStyleLexer {
    CLexer() { super(false, false, true); }

    @Override void define() {
        keyword("auto", "break", "case", "const", "continue", "default", "do", "else", "enum", "extern",
                "for", "goto", "if", "inline", "register", "restrict", "return", "sizeof", "static",
                "struct", "switch", "typedef", "union", "volatile", "while", "_Alignas", "_Atomic",
                "_Generic", "_Noreturn", "_Static_assert", "_Thread_local");
        type("char", "double", "float", "int", "long", "short", "signed", "unsigned", "void", "_Bool",
                "size_t", "ssize_t", "int8_t", "int16_t", "int32_t", "int64_t", "uint8_t", "uint16_t",
                "uint32_t", "uint64_t", "FILE");
        literal("NULL", "true", "false");
    }
}
