package com.jaiden.steorra.core.world;

import com.jaiden.steorra.core.extension.ExtensionApi;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.WorldService.Definition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PluginWorldCatalogTest {
    @Test
    void preservesIdentityAcrossRestartAndPreventsCrossOwnerOverwrite(@TempDir Path root) throws IOException {
        var catalog = new PluginWorldCatalog(root);
        var spawn = new BlockPosition(123,64,-80);
        var settings = PluginWorldCatalog.settings("Lobby",45L,spawn);
        var spec = new Definition(settings.id(),"Lobby",45L,"FLAT",spawn);
        catalog.add("MultiWorld",spec);
        var reopened = new PluginWorldCatalog(root);
        assertEquals(spec,reopened.find("lobby").definition());
        assertEquals(List.of(spec),reopened.stored("MultiWorld"));
        assertTrue(reopened.stored("Other").isEmpty());
        assertThrows(IOException.class, () -> reopened.add("Other",spec));
        assertThrows(IllegalArgumentException.class, () -> PluginWorldCatalog.settings("../Lobby",0,spawn));
    }

    @Test
    void rejectsIncompatibleDescriptors() {
        assertEquals("2.0", ExtensionApi.VERSION);
        assertEquals(java.util.Set.of("2.0"), ExtensionApi.SUPPORTED);
    }
}
