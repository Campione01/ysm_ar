package ysmar.hooks;

import java.util.List;

/**
 * One hook point of a host mod: a class, or a field or method of it, that a branch of this mod needs, as
 * META-INF/hooks/ysm_ar.json lists it (schema 1). name and desc are empty for a hook on a class, which may still list
 * members it needs and supertypes it has to have; desc alone is empty for an attachment type, named by its id.
 */
public record Hook(String host, String branch, String kind, String owner, String name, String desc, List<Member> members, List<String> supertypes) {
    /**
     * A member the hook reads or calls, with what its access has to be: "public", "static", "!static" as the manifest
     * says them, where "public" also asks for a public class that declares it, and "abstract", which the manifest
     * cannot say: abstract and declared in the owner itself.
     */
    public record Member(String kind, String owner, String name, String desc, List<String> access) {
        public Member {
            access = List.copyOf(access);
        }

        public boolean isStatic() {
            return access.contains("static");
        }

        @Override
        public String toString() {
            return kind + " " + owner + "#" + name + " " + desc;
        }
    }

    public Hook {
        members = List.copyOf(members);
        supertypes = List.copyOf(supertypes);
    }

    /** The part of a WARN line before the parenthesis: the class, or the class with the member. */
    public String head() {
        return name.isEmpty() ? owner : owner + "#" + name + desc;
    }

    /** A hook on a class alone, which has to extend or implement the supertypes given. */
    public static Hook type(String host, String branch, String owner, String... supertypes) {
        return new Hook(host, branch, "api", owner, "", "", List.of(), List.of(supertypes));
    }

    /** A hook on one method of a class, which the hook calls. */
    public static Hook method(String host, String branch, String owner, String name, String desc, List<String> access) {
        return new Hook(host, branch, "api", owner, name, desc, List.of(new Member("method", owner, name, desc, access)), List.of());
    }

    /** A hook on a class for one field of it, which the hook reads: the field is named among the members only. */
    public static Hook field(String host, String branch, String owner, String name, String desc, List<String> access) {
        return new Hook(host, branch, "api", owner, "", "", List.of(new Member("field", owner, name, desc, access)), List.of());
    }

    /** The method a mixin injects into; @At HEAD and @At RETURN need no anchor. */
    public static Hook mixin(String host, String branch, String owner, String name, String desc) {
        return new Hook(host, branch, "mixin", owner, name, desc, List.of(), List.of());
    }
}
