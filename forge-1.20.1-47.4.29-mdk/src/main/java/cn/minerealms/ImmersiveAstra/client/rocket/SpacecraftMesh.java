package cn.minerealms.ImmersiveAstra.client.rocket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.mojang.logging.LogUtils;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.WeakHashMap;

final class SpacecraftMesh {
    static final String CRAFT="saturn_square";
    record Box(String part,float x0,float y0,float z0,float x1,float y1,float z1,float r,float g,float b,float a,ResourceLocation texture,float[] uv) {
        Box(String part,float x0,float y0,float z0,float x1,float y1,float z1,float r,float g,float b,float a){this(part,x0,y0,z0,x1,y1,z1,r,g,b,a,RocketRenderer.WHITE,new float[]{0,0,1,1});}
    }
    record Mesh(String part,ResourceLocation texture,float r,float g,float b,float a,float[][] positions,float[][] normals,float[][] uv,int[] indices) {}
    record Hardpoint(String name,String part,String engine,Vec3 position,Vec3 direction,float radius) {}
    record Hinge(Vec3 pivot,Vec3 axis,float degrees) {}
    private static final Map<String,List<Box>> CACHE=new HashMap<>();
    private static final Map<String,List<Mesh>> MESHES=new HashMap<>();
    private static final Map<String,List<Hardpoint>> HARDPOINTS=new HashMap<>();
    private static final Map<String,Hinge> HINGES=new HashMap<>();
    private static final Map<Mesh,List<BakedQuad>> BAKED_MESHES=new HashMap<>();
    private static final Map<Box,List<BakedQuad>> BAKED_BOXES=new HashMap<>();
    private static final Map<String,List<Batch>> BATCHES=new HashMap<>();
    private SpacecraftMesh() {}
    static void clear(){
        if(!RenderSystem.isOnRenderThread()){RenderSystem.recordRenderCall(SpacecraftMesh::clear);return;}
        BATCHES.values().stream().flatMap(List::stream).forEach(Batch::close);BATCHES.clear();
        CACHE.clear();MESHES.clear();HARDPOINTS.clear();HINGES.clear();BAKED_MESHES.clear();BAKED_BOXES.clear();
        HvRenderers.clear();
    }
    private record BatchKey(String part,ResourceLocation texture,boolean translucent) {}
    static List<Batch> batches(String file){return BATCHES.computeIfAbsent(file,SpacecraftMesh::batch);}
    private static List<Batch> batch(String file){
        Map<BatchKey,Batch> groups=new LinkedHashMap<>();
        for(Box box:load(file))groups.computeIfAbsent(new BatchKey(box.part,box.texture,box.a<.99f),Batch::new).boxes.add(box);
        for(Mesh mesh:meshes(file))groups.computeIfAbsent(new BatchKey(mesh.part,mesh.texture,mesh.a<.99f),Batch::new).meshes.add(mesh);
        return List.copyOf(groups.values());
    }
    private record ClippedBatch(List<AABB> hatches, Matrix4f transform, List<Box> boxes, List<Mesh> meshes,
                                List<Mesh> generated) {
        boolean changed() { return boxes != null; }
    }

    static final class Batch {
        private final BatchKey key;
        private final List<Box> boxes=new ArrayList<>();
        private final List<Mesh> meshes=new ArrayList<>();
        private final Map<Entity, ClippedBatch> padVariants = new WeakHashMap<>();
        private VertexBuffer buffer;
        private boolean shaderpack;
        Batch(BatchKey key){this.key=key;}
        String part(){return key.part;}
        boolean translucent(){return key.translucent;}
        void drawPad(Entity pad, Matrix4f transform, List<AABB> hatches, PoseStack.Pose pose,
                     MultiBufferSource source, int light) {
            if (hatches.isEmpty()) { draw(pose, source, light); return; }
            var trimmed = padVariants.get(pad);
            if (trimmed == null || !trimmed.hatches.equals(hatches) || !trimmed.transform.equals(transform)) {
                trimmed = clip(transform, hatches);
                padVariants.put(pad, trimmed);
            }
            if (!trimmed.changed()) { draw(pose, source, light); return; }
            var type = key.translucent ? RenderType.entityTranslucent(key.texture) : RenderType.entitySolid(key.texture);
            var vertices = source.getBuffer(type);
            for (var box : trimmed.boxes) box(pose, vertices, box, light);
            for (var mesh : trimmed.meshes) mesh(pose, vertices, mesh, light);
            for (var mesh : trimmed.generated) emitMesh(pose, vertices, mesh, light);
        }

        private ClippedBatch clip(Matrix4f transform, List<AABB> hatches) {
            var remainingBoxes = new ArrayList<Box>();
            var remainingMeshes = new ArrayList<Mesh>();
            var generated = new ArrayList<Mesh>();
            for (var box : boxes) {
                var trimmed = cutMesh(boxMesh(box), transform, hatches);
                if (trimmed == null) remainingBoxes.add(box);
                else if (trimmed.indices.length > 0) generated.add(trimmed);
            }
            for (var mesh : meshes) {
                var trimmed = cutMesh(mesh, transform, hatches);
                if (trimmed == null) remainingMeshes.add(mesh);
                else if (trimmed.indices.length > 0) generated.add(trimmed);
            }
            if (remainingBoxes.size() == boxes.size() && remainingMeshes.size() == meshes.size())
                return new ClippedBatch(hatches, new Matrix4f(transform), null, null, null);
            return new ClippedBatch(hatches, new Matrix4f(transform), remainingBoxes, remainingMeshes, generated);
        }

        void draw(PoseStack.Pose pose,MultiBufferSource source,int light){
            RenderType type=key.translucent?RenderType.entityTranslucent(key.texture):RenderType.entitySolid(key.texture);
            if(key.translucent){
                VertexConsumer vertices=source.getBuffer(type);
                for(Box box:boxes)box(pose,vertices,box,light);
                for(Mesh mesh:meshes)mesh(pose,vertices,mesh,light);
                return;
            }
            // Immutable geometry is uploaded once; only its transform changes during flight.
            boolean active=ShaderpackBridge.isActive();
            if(buffer==null||shaderpack!=active){
                close();
                BufferBuilder builder=new BufferBuilder(256*1024);
                builder.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                PoseStack.Pose identity=new PoseStack().last();
                for(Box box:boxes)box(identity,builder,box,0);
                for(Mesh mesh:meshes)mesh(identity,builder,mesh,0);
                buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);
                try{buffer.bind();buffer.upload(builder.end());}finally{VertexBuffer.unbind();}
                shaderpack=active;
            }
            type.setupRenderState();
            Vector3f light0=null,light1=null;
            try{
                var shader=RenderSystem.getShader();
                if(shader!=null){
                    if(!active){
                        RenderSystem.setupShaderLights(shader);
                        var first=shader.getUniform("Light0_Direction");var second=shader.getUniform("Light1_Direction");
                        if(first!=null&&second!=null){
                            light0=new Vector3f(first.getFloatBuffer());light1=new Vector3f(second.getFloatBuffer());
                            Matrix3f inverseNormal=new Matrix3f(RenderSystem.getModelViewMatrix()).mul(pose.normal()).transpose();
                            RenderSystem.setShaderLights(inverseNormal.transform(new Vector3f(light0)).normalize(),inverseNormal.transform(new Vector3f(light1)).normalize());
                        }
                    }
                    buffer.bind();
                    // NEW_ENTITY keeps UV2 at attribute 4, including Oculus's extended format.
                    // A constant light attribute lets differently lit craft share the static VBO.
                    GL20.glDisableVertexAttribArray(4);GL30.glVertexAttribI2i(4,light&65535,light>>>16);
                    buffer.drawWithShader(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose()),RenderSystem.getProjectionMatrix(),shader);
                }
            }finally{
                if(light0!=null)RenderSystem.setShaderLights(light0,light1);
                GL30.glVertexAttribI2i(4,0,0);VertexBuffer.unbind();type.clearRenderState();
            }
        }
        void close(){if(buffer!=null){buffer.close();buffer=null;}}
    }
    static List<Box> load(String file){return CACHE.computeIfAbsent(file,SpacecraftMesh::read);}
    static List<Mesh> meshes(String file){load(file);return MESHES.getOrDefault(file,List.of());}
    static List<Hardpoint> hardpoints(){load(CRAFT);return HARDPOINTS.getOrDefault(CRAFT,List.of());}
    static Hinge hinge(String part){load(CRAFT);return HINGES.get(part);}
    private static List<Box> read(String file){
        List<Box> boxes=new ArrayList<>();
        try(var input=Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath("immersiveastra","spacecraft/"+file+".json"));var reader=new InputStreamReader(input,StandardCharsets.UTF_8)){
            JsonObject root=new Gson().fromJson(reader,JsonObject.class); JsonObject materials=root.getAsJsonObject("materials");
            for(JsonElement element:root.has("boxes")?root.getAsJsonArray("boxes"):new JsonArray()){
                JsonObject o=element.getAsJsonObject();JsonArray from=o.getAsJsonArray("from"),to=o.getAsJsonArray("to");
                JsonObject material=materials.getAsJsonObject(o.get("material").getAsString());JsonArray color=material.getAsJsonArray("color");
                ResourceLocation texture=material.has("texture")?ResourceLocation.parse(material.get("texture").getAsString()):root.has("texture")?ResourceLocation.parse(root.get("texture").getAsString()):RocketRenderer.WHITE;
                JsonArray uv=o.has("uv")?o.getAsJsonArray("uv"):null;boolean textured=material.has("texture")||root.has("texture");
                boxes.add(new Box(o.get("part").getAsString(),from.get(0).getAsFloat(),from.get(1).getAsFloat(),from.get(2).getAsFloat(),to.get(0).getAsFloat(),to.get(1).getAsFloat(),to.get(2).getAsFloat(),textured?1:color.get(0).getAsFloat(),textured?1:color.get(1).getAsFloat(),textured?1:color.get(2).getAsFloat(),color.size()>3?color.get(3).getAsFloat():1,texture,uv==null?new float[]{0,0,1,1}:new float[]{uv.get(0).getAsFloat(),uv.get(1).getAsFloat(),uv.get(2).getAsFloat(),uv.get(3).getAsFloat()}));
            }
            List<Mesh> meshes=new ArrayList<>();
            for(JsonElement element:root.has("meshes")?root.getAsJsonArray("meshes"):new JsonArray()){
                JsonObject o=element.getAsJsonObject(),material=materials.getAsJsonObject(o.get("material").getAsString());JsonArray color=material.getAsJsonArray("color");
                float[][] positions=vectors(o.getAsJsonArray("positions")),normals=vectors(o.getAsJsonArray("normals")),uv=o.has("uv")?vectors(o.getAsJsonArray("uv")):new float[positions.length][2];
                JsonArray indexArray=o.getAsJsonArray("indices");int[] indices=new int[indexArray.size()];for(int i=0;i<indices.length;i++)indices[i]=indexArray.get(i).getAsInt();
                ResourceLocation texture=material.has("texture")?ResourceLocation.parse(material.get("texture").getAsString()):RocketRenderer.WHITE;
                meshes.add(new Mesh(o.get("part").getAsString(),texture,color.get(0).getAsFloat(),color.get(1).getAsFloat(),color.get(2).getAsFloat(),color.size()>3?color.get(3).getAsFloat():1,positions,normals,uv,indices));
            }
            MESHES.put(file,meshes);
            List<Hardpoint> hardpoints=new ArrayList<>();
            if(root.has("hardpoints"))for(JsonElement element:root.getAsJsonArray("hardpoints")){
                JsonObject point=element.getAsJsonObject();
                if(!point.has("engine"))continue;
                hardpoints.add(new Hardpoint(point.get("name").getAsString(),point.get("part").getAsString(),point.get("engine").getAsString(),vector(point.getAsJsonArray("position")),vector(point.getAsJsonArray("direction")),point.get("radius").getAsFloat()));
            }
            HARDPOINTS.put(file,hardpoints);
            if(root.has("animations"))for(var entry:root.getAsJsonObject("animations").entrySet()){
                JsonObject animation=entry.getValue().getAsJsonObject();
                if(animation.has("pivot") && animation.has("axis"))HINGES.put(entry.getKey(),new Hinge(vector(animation.getAsJsonArray("pivot")),vector(animation.getAsJsonArray("axis")),animation.has("open_degrees")?animation.get("open_degrees").getAsFloat():65));
            }
        }catch(Exception exception){
            LogUtils.getLogger().error("Cannot load spacecraft asset {}",file,exception);
            if(file.equals(CRAFT)){
                boxes.add(new Box("cm",-4,-3,-4,4,3,4,.85f,.85f,.85f,1));
                boxes.add(new Box("sm",-4,-11,-4,4,-3,4,.6f,.6f,.65f,1));
                boxes.add(new Box("s1",-7,-113,-7,7,-73,7,.9f,.9f,.9f,1));
                boxes.add(new Box("s2",-7,-67,-7,7,-41,7,.9f,.9f,.9f,1));
                boxes.add(new Box("s3",-5,-36,-5,5,-19,5,.9f,.9f,.9f,1));
            }else boxes.add(new Box("platform",-32,0,-28,32,8,28,.35f,.35f,.35f,1));
        }
        return boxes;
    }
    private static Mesh cutMesh(Mesh mesh, Matrix4f transform, List<AABB> hatches) {
        var cut = HatchMeshClipper.clip(flatten(mesh.positions, 3), flatten(mesh.normals, 3),
                flatten(mesh.uv, 2), mesh.indices, transform, hatches);
        if (cut == null) return null;
        return new Mesh(mesh.part, mesh.texture, mesh.r, mesh.g, mesh.b, mesh.a, vectors(cut.positions(), 3),
                vectors(cut.normals(), 3), vectors(cut.uv(), 2), cut.triangles());
    }

    private static float[] flatten(float[][] vectors, int width) {
        if (vectors.length == 0) return null;
        float[] output = new float[vectors.length * width];
        for (int i = 0; i < vectors.length; i++) System.arraycopy(vectors[i], 0, output, i * width, width);
        return output;
    }

    private static float[][] vectors(float[] values, int width) {
        float[][] output = new float[values.length / width][width];
        for (int i = 0; i < output.length; i++) System.arraycopy(values, i * width, output[i], 0, width);
        return output;
    }

    private static float[][] vectors(JsonArray array){float[][] result=new float[array.size()][];for(int i=0;i<result.length;i++){JsonArray vector=array.get(i).getAsJsonArray();result[i]=new float[vector.size()];for(int j=0;j<result[i].length;j++)result[i][j]=vector.get(j).getAsFloat();}return result;}
    private static Vec3 vector(JsonArray array){return new Vec3(array.get(0).getAsDouble(),array.get(1).getAsDouble(),array.get(2).getAsDouble());}
    static void mesh(PoseStack.Pose pose,VertexConsumer v,Mesh mesh,int light){
        if(mesh.a>=.99f){
            for(BakedQuad quad:BAKED_MESHES.computeIfAbsent(mesh,SpacecraftMesh::bake))v.putBulkData(pose,quad,mesh.r,mesh.g,mesh.b,light,OverlayTexture.NO_OVERLAY);
            return;
        }
        emitMesh(pose, v, mesh, light);
    }

    private static void emitMesh(PoseStack.Pose pose, VertexConsumer v, Mesh mesh, int light) {
        for(int i=0;i+2<mesh.indices.length;i+=3)for(int corner=0;corner<4;corner++){
            int index=mesh.indices[i+Math.min(corner,2)];
            if(index<0||index>=mesh.positions.length)continue;
            float[] p=mesh.positions[index],n=index<mesh.normals.length?mesh.normals[index]:new float[]{0,1,0},uv=index<mesh.uv.length?mesh.uv[index]:new float[]{0,0};
            v.vertex(pose.pose(),p[0],p[1],p[2]).color(mesh.r,mesh.g,mesh.b,mesh.a).uv(uv[0],uv[1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.normal(),n[0],n[1],n[2]).endVertex();
        }
    }
    private static List<BakedQuad> bake(Mesh mesh){
        List<BakedQuad> quads=new ArrayList<>(mesh.indices.length/3);
        for(int i=0;i+2<mesh.indices.length;i+=3){
            float[][] points=new float[4][],normals=new float[4][],uv=new float[4][];
            for(int corner=0;corner<4;corner++){
                int index=mesh.indices[i+Math.min(corner,2)];
                points[corner]=mesh.positions[index];normals[corner]=mesh.normals[index];uv[corner]=mesh.uv[index];
            }
            quads.add(quad(points,normals,uv));
        }
        return quads;
    }
    private static BakedQuad quad(float[][] positions,float[][] normals,float[][] uv){
        int[] data=new int[32];
        for(int i=0;i<4;i++){
            int offset=i*8;
            data[offset]=Float.floatToRawIntBits(positions[i][0]);data[offset+1]=Float.floatToRawIntBits(positions[i][1]);data[offset+2]=Float.floatToRawIntBits(positions[i][2]);
            data[offset+3]=-1;data[offset+4]=Float.floatToRawIntBits(uv[i][0]);data[offset+5]=Float.floatToRawIntBits(uv[i][1]);
            data[offset+7]=((int)(normals[i][0]*127)&255)|(((int)(normals[i][1]*127)&255)<<8)|(((int)(normals[i][2]*127)&255)<<16);
        }
        TextureAtlasSprite sprite=Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(ResourceLocation.withDefaultNamespace("block/white_concrete"));
        return new BakedQuad(data,-1,Direction.getNearest(normals[0][0],normals[0][1],normals[0][2]),sprite,true);
    }
    static void box(PoseStack.Pose pose,VertexConsumer v,Box b,int light){
        if(b.a>=.99f){for(BakedQuad quad:BAKED_BOXES.computeIfAbsent(b,SpacecraftMesh::bake))v.putBulkData(pose,quad,b.r,b.g,b.b,light,OverlayTexture.NO_OVERLAY);}
        else box(pose,v,b.x0,b.y0,b.z0,b.x1,b.y1,b.z1,b.r,b.g,b.b,b.a,light,b.uv);
    }
    private static float[][] boxFaces(Box b){
        float x0=b.x0,y0=b.y0,z0=b.z0,x1=b.x1,y1=b.y1,z1=b.z1;
        return new float[][]{
            {x0,y0,z0,x0,y1,z0,x1,y1,z0,x1,y0,z0},{x1,y0,z1,x1,y1,z1,x0,y1,z1,x0,y0,z1},
            {x0,y0,z1,x0,y1,z1,x0,y1,z0,x0,y0,z0},{x1,y0,z0,x1,y1,z0,x1,y1,z1,x1,y0,z1},
            {x0,y1,z0,x0,y1,z1,x1,y1,z1,x1,y1,z0},{x0,y0,z1,x0,y0,z0,x1,y0,z0,x1,y0,z1}};
    }

    private static final float[][] BOX_NORMALS={{0,0,-1},{0,0,1},{-1,0,0},{1,0,0},{0,1,0},{0,-1,0}};
    private static Mesh boxMesh(Box b) {
        var faces = boxFaces(b);
        float[][] points = new float[24][3], normals = new float[24][], uv = new float[24][];
        int[] indices = new int[36];
        for (int face = 0; face < faces.length; face++) {
            int vertex = face * 4, triangle = face * 6;
            for (int i = 0; i < 4; i++) {
                System.arraycopy(faces[face], i * 3, points[vertex + i], 0, 3);
                normals[vertex + i] = BOX_NORMALS[face];
                uv[vertex + i] = boxUv(b, i);
            }
            int[] corners = {0, 1, 2, 0, 2, 3};
            for (int i = 0; i < corners.length; i++) indices[triangle + i] = vertex + corners[i];
        }
        return new Mesh(b.part, b.texture, b.r, b.g, b.b, b.a, points, normals, uv, indices);
    }

    private static float[] boxUv(Box b, int index) {
        return new float[]{index < 2 ? b.uv[2] : b.uv[0], index == 0 || index == 3 ? b.uv[3] : b.uv[1]};
    }

    private static List<BakedQuad> bake(Box b) {
        var faces = boxFaces(b);
        List<BakedQuad> quads=new ArrayList<>(6);
        for(int face=0;face<6;face++){
            float[][] positions=new float[4][3],vertexNormals=new float[4][],uv=new float[4][2];
            for(int i=0;i<4;i++){
                System.arraycopy(faces[face],i*3,positions[i],0,3);vertexNormals[i]=BOX_NORMALS[face];
                uv[i]=boxUv(b, i);
            }
            quads.add(quad(positions,vertexNormals,uv));
        }
        return quads;
    }
    static void box(PoseStack.Pose pose,VertexConsumer v,float x0,float y0,float z0,float x1,float y1,float z1,float r,float g,float b,float a,int light,float[] uv){
        face(pose,v,new float[]{x0,y0,z0,x0,y1,z0,x1,y1,z0,x1,y0,z0},0,0,-1,r,g,b,a,light,uv);
        face(pose,v,new float[]{x1,y0,z1,x1,y1,z1,x0,y1,z1,x0,y0,z1},0,0,1,r,g,b,a,light,uv);
        face(pose,v,new float[]{x0,y0,z1,x0,y1,z1,x0,y1,z0,x0,y0,z0},-1,0,0,r,g,b,a,light,uv);
        face(pose,v,new float[]{x1,y0,z0,x1,y1,z0,x1,y1,z1,x1,y0,z1},1,0,0,r,g,b,a,light,uv);
        face(pose,v,new float[]{x0,y1,z0,x0,y1,z1,x1,y1,z1,x1,y1,z0},0,1,0,r,g,b,a,light,uv);
        face(pose,v,new float[]{x0,y0,z1,x0,y0,z0,x1,y0,z0,x1,y0,z1},0,-1,0,r,g,b,a,light,uv);
    }
    static void face(PoseStack.Pose pose,VertexConsumer v,float[] xyz,float nx,float ny,float nz,float r,float g,float b,float a,int light){
        face(pose,v,xyz,nx,ny,nz,r,g,b,a,light,new float[]{0,0,1,1});
    }
    static void face(PoseStack.Pose pose,VertexConsumer v,float[] xyz,float nx,float ny,float nz,float r,float g,float b,float a,int light,float[] uv){
        Matrix4f m=pose.pose(); Matrix3f n=pose.normal();
        for(int i=0;i<4;i++)v.vertex(m,xyz[i*3],xyz[i*3+1],xyz[i*3+2]).color(r,g,b,a).uv(i<2?uv[2]:uv[0],i==0||i==3?uv[3]:uv[1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n,nx,ny,nz).endVertex();
    }
}
