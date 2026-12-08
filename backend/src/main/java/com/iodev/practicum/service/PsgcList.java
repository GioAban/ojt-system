package com.iodev.practicum.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Batch 29: ang listahan ng province, city / municipality at barangay (PSGC ng Philippine Statistics Authority),
 * kasama sa app (walang tawag sa labas). Binabasa nang isang beses sa pag-start mula sa app.psgc.resource
 * (default classpath:psgc/psgc.json.gz, gawa ng frontend/scripts/psgc-build.mjs).
 * Anyo: {"version", "source", "provinces": [{"code", "name", "cities": [{"code", "name", "barangays": [[code, name]]}]}]}
 * Kapag wala ang file, available() = false at tinatanggihan ang bahagi-bahaging address (ang lumang teksto ay gumagana pa rin).
 */
@Service
public class PsgcList {

    private static final Logger log = LoggerFactory.getLogger(PsgcList.class);

    public record Place(String code, String name, String parentCode) {}

    private final Map<String, Place> provinces = new HashMap<>();
    private final Map<String, Place> cities = new HashMap<>();
    private final Map<String, Place> barangays = new HashMap<>();
    private String version = "";

    public PsgcList(ResourceLoader loader, @Value("${app.psgc.resource:classpath:psgc/psgc.json.gz}") String location) {
        Resource r = loader.getResource(location);
        if (!r.exists()) {
            log.warn("The place list (PSGC) was not found at {}. Structured addresses can't be saved until it is added.", location);
            return;
        }
        try (InputStream raw = r.getInputStream();
             InputStream in = location.endsWith(".gz") ? new GZIPInputStream(raw) : raw) {
            JsonNode root = JsonMapper.builder().build().readTree(in);
            version = root.path("version").asString("");
            for (JsonNode p : root.path("provinces")) {
                String pc = p.path("code").asString();
                provinces.put(pc, new Place(pc, p.path("name").asString(), null));
                for (JsonNode c : p.path("cities")) {
                    String cc = c.path("code").asString();
                    cities.put(cc, new Place(cc, c.path("name").asString(), pc));
                    for (JsonNode b : c.path("barangays")) {
                        String bc = b.get(0).asString();
                        barangays.put(bc, new Place(bc, b.get(1).asString(), cc));
                    }
                }
            }
            log.info("Place list {}: {} provinces, {} cities / municipalities, {} barangays.",
                    version, provinces.size(), cities.size(), barangays.size());
        } catch (Exception e) {
            provinces.clear();
            cities.clear();
            barangays.clear();
            log.error("The place list (PSGC) at {} could not be read. Structured addresses can't be saved.", location, e);
        }
    }

    public boolean available() { return !provinces.isEmpty(); }
    public String version() { return version; }
    public Place province(String code) { return code == null ? null : provinces.get(code); }
    public Place city(String code) { return code == null ? null : cities.get(code); }
    public Place barangay(String code) { return code == null ? null : barangays.get(code); }
}
