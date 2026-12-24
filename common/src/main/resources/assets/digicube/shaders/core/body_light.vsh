#version 330

#moj_import <minecraft:globals.glsl>
#moj_import <minecraft:chunksection.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:fog.glsl>

in vec3 Position;
in vec2 UV0;
in ivec2 UV2;
in vec4 Color;

out vec2 texCoord0;
out vec4 vertexColor;
out float sphericalVertexDistance;
out float cylindricalVertexDistance;

uniform sampler2D Sampler2;
uniform sampler2D BodyCover;

struct LightField {
    ivec4 fromTile;
    ivec4 toTile;
    vec4 center;
};

layout(std140) uniform BodyFields {
    float progress;
    int fieldCount;
    vec2 padding;
    LightField lights[4];
};

// A tile contains 32 heights, each a row of 32 by 32 corner samples.
float limitAt(ivec3 corner, ivec4 tile) {
    ivec3 p = corner - tile.xyz;
    if (any(lessThan(p, ivec3(0))) || any(greaterThanEqual(p, ivec3(32)))) return 0.0;
    return 15.0 * texelFetch(BodyCover, ivec2(p.x + 32 * p.z, tile.w + p.y), 0).r;
}

float movingLight() {
    float result = 0.0;
    for (int i = 0; i < fieldCount; ++i) {
        LightField field = lights[i];
        vec3 local = vec3(ChunkPosition - field.toTile.xyz) + Position;
        vec3 d = abs(local - field.center.xyz);
        float level = field.center.w - (d.x + d.y + d.z);
        if (level <= result) continue;
        ivec3 corner = ChunkPosition + ivec3(floor(Position + 0.5));
        float cover = limitAt(corner, field.toTile);
        if (field.fromTile.w != field.toTile.w) {
            cover = mix(limitAt(corner, field.fromTile), cover, progress);
        }
        result = max(result, min(level, cover));
    }
    return result;
}

void main() {
    vec3 worldOffset = vec3(ChunkPosition - CameraBlockPos) + CameraOffset + Position;
    gl_Position = ProjMat * (ModelViewMat * vec4(worldOffset, 1.0));
    cylindricalVertexDistance = fog_cylindrical_distance(worldOffset);
    sphericalVertexDistance = fog_spherical_distance(worldOffset);
    texCoord0 = UV0;

    // Only raise the block coordinate. The ordinary linear lightmap keeps sky, gamma and night vision.
    vec2 light = vec2(UV2) / 16.0;
    light.x = max(light.x, movingLight());
    vertexColor = Color * texture(Sampler2, (clamp(light, 0.0, 15.0) + 0.5) / 16.0);
}
