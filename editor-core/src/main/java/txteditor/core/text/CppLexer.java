package txteditor.core.text;

/** C++：在 C 之上补类、命名空间、模板与字面量。 */
final class CppLexer extends CLexer {
    @Override void define() {
        super.define();
        keyword("catch", "class", "constexpr", "const_cast", "delete", "dynamic_cast", "explicit",
                "export", "friend", "mutable", "namespace", "new", "noexcept", "operator", "private",
                "protected", "public", "reinterpret_cast", "static_assert", "static_cast", "template",
                "this", "throw", "try", "typeid", "typename", "using", "virtual", "override", "final");
        literal("nullptr");
    }
}
