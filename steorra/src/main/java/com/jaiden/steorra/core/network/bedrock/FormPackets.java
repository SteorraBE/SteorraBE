package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.packet.BedrockForms.*;
import org.jose4j.json.JsonUtil;
import java.util.List;
import java.util.Map;

final class FormPackets {
    private FormPackets() {}

    public static SettingsResponse settings(com.jaiden.steorra.api.world.World world, boolean pvp) {
        var rules = world.rules();
        String border = rules.borderRadius() == 0 ? "Unlimited" : rules.borderRadius() + " blocks";
        String text = "World: " + world.name() + "\nBorder radius: " + border
                + "\nPvP: " + (pvp ? "On" : "Off")
                + "\nFall damage: " + (rules.fallDamage() ? "On" : "Off")
                + "\nNatural regeneration: " + (rules.naturalRegeneration() ? "On" : "Off");
        return new SettingsResponse(JsonUtil.toJson(Map.of("type", "custom_form", "title", "Server settings",
                "content", List.of(Map.of("type", "label", "text", text)))));
    }

    public static Request buttons(int id, com.jaiden.steorra.core.extension.PluginScreen.Form form) {
        return new Request(id, JsonUtil.toJson(Map.of("type", "form", "title", form.title(),
                "content", form.body(), "buttons", form.buttons().stream().map(s -> Map.of("text", s)).toList())));
    }

}
