package com.jaiden.steorra.core.extension;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;

final class ExtensionClassLoader extends URLClassLoader {
    private List<ExtensionClassLoader> dependencies = List.of();

    ExtensionClassLoader(URL source) {
        super(new URL[]{source}, com.jaiden.steorra.extension.Extension.class.getClassLoader());
    }

    void dependencies(List<ExtensionClassLoader> loaders) { dependencies = List.copyOf(loaders); }

    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        for (var dependency : dependencies) {
            try { return dependency.loadClass(name); }
            catch (ClassNotFoundException ignored) {}
        }
        return super.findClass(name);
    }
}
