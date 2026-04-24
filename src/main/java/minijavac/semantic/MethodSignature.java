package minijavac.semantic;

import minijavac.ast.Type;

import java.util.List;

public record MethodSignature(String name, Type returnType, List<Type> paramTypes) {
    public String jvmDescriptor() {
        StringBuilder sb = new StringBuilder("(");
        for (Type t : paramTypes) sb.append(t.jvmDescriptor());
        sb.append(")").append(returnType.jvmDescriptor());
        return sb.toString();
    }
}
