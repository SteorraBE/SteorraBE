package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.BuildingStorage.SignText;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockForms;
import org.jose4j.json.JsonUtil;
import org.jose4j.lang.JoseException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

record SignEditor(int id, World world, BlockPosition position, SignText original) {
    BedrockForms.Request request() {
        var fields = new ArrayList<Map<String, String>>();
        var lines = original.text().split("\n", -1);
        for (int i = 0; i < 4; i++) {
            fields.add(Map.of("type", "input", "text", "Line " + (i + 1),
                    "placeholder", "Up to 32 characters", "default", i < lines.length ? lines[i] : ""));
        }
        return new BedrockForms.Request(id, JsonUtil.toJson(Map.of("type", "custom_form",
                "title", "Edit sign", "content", fields)));
    }

    static SignText parse(String response) {
        if (response == null) return null;
        try {
            var object = JsonUtil.parseJson("{\"lines\":" + response + "}");
            if (object.size() != 1 || !(object.get("lines") instanceof List<?> lines) || lines.size() != 4) return null;
            var text = new ArrayList<String>();
            for (var value : lines) {
                if (!(value instanceof String line) || line.contains("\n") || line.indexOf('\u00a7') >= 0) return null;
                text.add(line);
            }
            return new SignText(String.join("\n", text));
        } catch (JoseException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
