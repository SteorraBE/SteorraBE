package com.jaiden.steorra.api.plugin;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;

final class PluginClassLoader extends URLClassLoader {
    private List<PluginClassLoader> dependencies = List.of();

    PluginClassLoader(URL source) {
        super(new URL[]{source}, Plugin.class.getClassLoader());
    }

    void dependencies(List<PluginClassLoader> loaders) { dependencies = List.copyOf(loaders); }

    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        for (var dependency : dependencies) {
            try { return dependency.loadClass(name); }
            catch (ClassNotFoundException ignored) {}
        }
        return super.findClass(name);
    }
}
