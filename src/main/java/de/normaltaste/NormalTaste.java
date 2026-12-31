package de.normaltaste;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class NormalTaste implements ClientModInitializer {
    // Solange diese Datei existiert, ist der Normal-Modus AN.
    // Darin stehen deine eigenen Werte, auch nach einem Neustart.
    private final Path sicherung =
            FabricLoader.getInstance().getConfigDir().resolve("normaltaste.properties");

    @Override
    public void onInitializeClient() {
        KeyMapping.Category kategorie = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("normaltaste", "haupt"));
        KeyMapping taste = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.normaltaste.umschalten",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_B,
                kategorie));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (taste.consumeClick()) {
                umschalten(client);
            }
        });
    }

    private void umschalten(Minecraft client) {
        try {
            if (Files.exists(sicherung)) {
                zuruecksetzen(client.options);
                melden(client, "Normal-Modus AUS: deine Einstellungen");
            } else {
                normalSetzen(client.options);
                melden(client, "Normal-Modus AN");
            }
            client.options.save();
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
            melden(client, "Normal-Taste: Fehler, siehe Log");
        }
    }

    private void normalSetzen(Options o) throws IOException {
        Properties p = new Properties();
        p.setProperty("damageTilt", String.valueOf(o.damageTiltStrength().get()));
        p.setProperty("partikel", o.particles().get().name());
        p.setProperty("helligkeit", String.valueOf(o.gamma().get()));
        Object[] sodium = sodiumExtra();
        if (sodium != null) sodiumMerken(sodium[1], p);
        // Erst speichern, dann ändern, damit nichts verloren geht.
        try (Writer w = Files.newBufferedWriter(sicherung)) {
            p.store(w, "Eigene Einstellungen");
        }
        o.damageTiltStrength().set(1.0);        // 100 %
        o.particles().set(ParticleStatus.ALL);  // Partikel: Alle
        o.gamma().set(0.5);                     // Helligkeit: 50 %
        if (sodium != null) sodiumAllesAn(sodium);
    }

    private void zuruecksetzen(Options o) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(sicherung)) {
            p.load(r);
        }
        o.damageTiltStrength().set(Double.parseDouble(p.getProperty("damageTilt")));
        o.particles().set(ParticleStatus.valueOf(p.getProperty("partikel")));
        o.gamma().set(Double.parseDouble(p.getProperty("helligkeit")));
        Object[] sodium = sodiumExtra();
        if (sodium != null) sodiumZurueck(sodium, p);
        Files.delete(sicherung);
    }

    // Sodium Extra: {Einstellungen, Partikel-Einstellungen} oder null, wenn nicht installiert.
    private Object[] sodiumExtra() {
        if (!FabricLoader.getInstance().isModLoaded("sodium-extra")) return null;
        try {
            Object optionen = Class.forName("me.flashyreese.mods.sodiumextra.client.SodiumExtraClientMod")
                    .getMethod("options").invoke(null);
            Object partikel = optionen.getClass().getField("particleSettings").get(optionen);
            return new Object[] {optionen, partikel};
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Sodium Extra hat sich geändert", e);
        }
    }

    // "particles" ist das Kästchen "All".
    private static final String[] SCHALTER = {"particles", "rainSplash", "blockBreak", "blockBreaking"};

    @SuppressWarnings("unchecked")
    private Map<Object, Boolean> einzelne(Object partikel) throws ReflectiveOperationException {
        return (Map<Object, Boolean>) partikel.getClass().getField("otherMap").get(partikel);
    }

    private void sodiumMerken(Object partikel, Properties p) {
        try {
            for (String name : SCHALTER) {
                p.setProperty("sodium." + name,
                        String.valueOf(partikel.getClass().getField(name).getBoolean(partikel)));
            }
            List<String> aus = new ArrayList<>();
            einzelne(partikel).forEach((id, an) -> {
                if (!an) aus.add(id.toString());
            });
            p.setProperty("sodium.aus", String.join(",", aus));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Sodium Extra hat sich geändert", e);
        }
    }

    private void sodiumAllesAn(Object[] sodium) {
        try {
            for (String name : SCHALTER) {
                sodium[1].getClass().getField(name).setBoolean(sodium[1], true);
            }
            Map<Object, Boolean> map = einzelne(sodium[1]);
            for (Object id : new ArrayList<>(map.keySet())) {
                map.put(id, true);
            }
            sodium[0].getClass().getMethod("writeChanges").invoke(sodium[0]);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Sodium Extra hat sich geändert", e);
        }
    }

    private void sodiumZurueck(Object[] sodium, Properties p) {
        if (p.getProperty("sodium.particles") == null) return;
        try {
            for (String name : SCHALTER) {
                sodium[1].getClass().getField(name)
                        .setBoolean(sodium[1], Boolean.parseBoolean(p.getProperty("sodium." + name)));
            }
            List<String> aus = List.of(p.getProperty("sodium.aus", "").split(","));
            Map<Object, Boolean> map = einzelne(sodium[1]);
            for (Object id : new ArrayList<>(map.keySet())) {
                if (aus.contains(id.toString())) map.put(id, false);
            }
            sodium[0].getClass().getMethod("writeChanges").invoke(sodium[0]);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Sodium Extra hat sich geändert", e);
        }
    }

    private void melden(Minecraft client, String text) {
        if (client.player != null) {
            client.player.displayClientMessage(Component.literal(text), true);
        }
    }
}
