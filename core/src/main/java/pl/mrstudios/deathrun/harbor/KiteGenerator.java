package pl.mrstudios.deathrun.harbor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.List;
import java.util.Random;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

final class KiteGenerator extends ChunkGenerator {
    private final KitePlan plan;
    private final BlockData[] colors;
    KiteGenerator(KitePlan layout) {
        plan=layout;
        var tokens=plan.colors();
        colors=new BlockData[tokens.size()];
        var invalid=new java.util.ArrayList<String>();
        for(int i=0;i<tokens.size();i++){
            String token=tokens.get(i);
            try { colors[i]=Bukkit.createBlockData("minecraft:"+token); }
            catch(IllegalArgumentException e) {invalid.add(token);}
        }
        if(!invalid.isEmpty())throw new IllegalArgumentException("无效港口方块 "+invalid);
    }
    @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo w){
        return new BiomeProvider(){
            @Override public Biome getBiome(WorldInfo i,int x,int y,int z){return Biome.LUKEWARM_OCEAN;}
            @Override public List<Biome> getBiomes(WorldInfo i){return List.of(Biome.LUKEWARM_OCEAN);}
        };
    }

    @Override public void generateNoise(WorldInfo world,Random unused,int cx,int cz,ChunkData data) {
        data.setRegion(0,data.getMinHeight(),0,16,data.getMinHeight()+1,16, Material.BEDROCK);
        data.setRegion(0,SEA-9,0,16,SEA-7,16,Material.SANDSTONE);
        data.setRegion(0,SEA-7,0,16,SEA+1,16,Material.WATER);
        short[] blocks=plan.chunk(cx,cz);
        if(blocks==null)return;
        for(int k=0;k<blocks.length;k++){
            int value=blocks[k];
            if(value!=0)data.setBlock(k&15,(k>>8)+Y+KitePlan.LOW,(k>>4)&15,colors[value]);
        }
    }
}
