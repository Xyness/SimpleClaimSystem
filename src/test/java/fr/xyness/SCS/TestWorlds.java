package fr.xyness.SCS;

import java.lang.reflect.Proxy;
import java.util.UUID;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;

import fr.xyness.SCS.Types.SafeChunk;

/** Worlds and chunks for tests, without a server: a world only knows its name and id. */
final class TestWorlds {

    private TestWorlds() {}

    static World world(String name) {
        UUID id = UUID.nameUUIDFromBytes(name.getBytes());
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getName": return name;
                case "getUID": return id;
                case "equals": return proxy == args[0];
                case "hashCode": return System.identityHashCode(proxy);
                case "toString": return "TestWorld{" + name + "}";
                default: throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    /** The chunk at chunk coordinates x, z of a world. */
    static Chunk chunk(World world, int x, int z) {
        return SafeChunk.of(new Location(world, x * 16 + 1, 64, z * 16 + 1));
    }
}
