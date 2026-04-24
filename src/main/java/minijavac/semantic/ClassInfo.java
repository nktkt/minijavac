package minijavac.semantic;

import java.util.Map;

public record ClassInfo(String name, Map<String, MethodSignature> methods) {}
