package minijavac.ast;

public enum Type {
    INT,
    BOOLEAN,
    VOID,
    STRING,         // java.lang.String value (string literals)
    STRING_ARRAY,   // only valid for main's parameter
    INT_ARRAY,      // int[] — allocatable with `new int[n]`
    ERROR;          // placeholder used after a type error so analysis can continue

    public String jvmDescriptor() {
        return switch (this) {
            case INT -> "I";
            case BOOLEAN -> "Z";
            case VOID -> "V";
            case STRING -> "Ljava/lang/String;";
            case STRING_ARRAY -> "[Ljava/lang/String;";
            case INT_ARRAY -> "[I";
            case ERROR -> throw new IllegalStateException("ERROR type has no descriptor");
        };
    }

    /** A reference-typed value is stored/loaded with the A- opcode family (ALOAD/ASTORE). */
    public boolean isReference() {
        return this == STRING || this == STRING_ARRAY || this == INT_ARRAY;
    }

    public boolean isNumeric() { return this == INT; }
    public boolean isBoolean() { return this == BOOLEAN; }
}
