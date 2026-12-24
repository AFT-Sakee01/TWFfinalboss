package dev.twf.finalboss.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import static java.lang.Math.*;

/** A fault surface through the original masonry, in world coordinates. Each column stays
 * intact below its fracture line, including the stonework supporting the towers. */
final class CastleFracture {
    private CastleFracture() {}
    // Values 0 and 1 also read the old 'thorns' flag on sites from 1.34.0.
    static final int THORNS=1, CORNER=2, BELL=3, KEEP=4, BRIDGE=5, OTHER=6;
    static int role(String piece) {
        return switch(piece) {
            case "tffcfth21" -> THORNS;
            case "tffcstto","tffclato" -> CORNER;
            case "tffcbelto" -> BELL;
            case "tffcsito","tffcento","tffcensito","tffcenboto","tffcwrt","tffcdamt" -> KEEP;
            case "tffcbri" -> BRIDGE;
            default -> OTHER;
        };
    }
    static int floor(BlockPos roof) { return roof.getY()-42; }

    private static int role(CastleCollapse.Part p) {
        if(p.role()!=0) return p.role();
        int a=p.x1()-p.x0(),b=p.z1()-p.z0(),h=p.y1()-p.y0();
        if(min(a,b)==6 && h==5) return BRIDGE;
        if(min(a,b)==20 && h>=60) return BELL;
        if((a==8 || a==12) && b==a && h>=48) return CORNER;
        return a==12 && b==12 && h>=9?KEEP:OTHER;
    }
    static int hash(int x,int z) {
        int h=x*0x1f1f1f1f+z*0x42b19765;
        h=(h^(h>>>16))*0x45d9f3b;
        return (h^(h>>>16))&0x7fffffff;
    }
    // Long diagonal breaks, wide breaches down to the courtyard, smaller teeth at the edge.
    private static int court(BlockPos roof,int x,int z) {
        int dx=x-roof.getX(), dz=z-roof.getZ(),r=max(abs(dx),abs(dz)),ground=floor(roof);
        if(r>24) return ground-3;
        int chip=hash(x,z)%5-2;
        if(r<=20) {
            // Leave the original nine pillars broken at different heights below the second floor.
            int u=round(dx/12f)*12,v=round(dz/12f)*12;
            if(abs(dx-u)<=1 && abs(dz-v)<=1)
                return ground+max(2,5+hash(roof.getX()+u,roof.getZ()+v)%9+chip);
            return ground;
        }
        int along=abs(dx)>abs(dz)?dz:dx;
        int face=abs(dx)>abs(dz)?(dx>0?0:1):(dz>0?2:3);
        int breakAt=switch(face) { case 0 -> -6; case 1 -> 7; case 2 -> -10; default -> 3; };
        double ramp=abs(along-breakAt)*1.28-4;
        double ridge=13+7*sin((along+9*face)*.26)+4*cos(along*.53+face);
        return ground+(int)max(0,min(28,min(ramp,ridge)+chip+(r-23)*2));
    }
    private static int tower(CastleCollapse.Part p,int x,int z,int role) {
        int cx=(p.x0()+p.x1())>>1,cz=(p.z0()+p.z1())>>1;
        int salt=hash(cx,cz),u=x-cx,v=z-cz;
        double angle=(salt%360)*PI/180.;
        double tilt=(u*cos(angle)+v*sin(angle))/max(4,(p.x1()-p.x0())/2);
        int height=p.y1()-p.y0(),chip=hash(x,z)%5-2;
        double slope=.4+.21*tilt+.11*sin((u-v)*.48+salt%17);
        if(role==CORNER) slope+=((cx<0?1:0)+(salt%5))*.036;
        if(role==BELL) slope+=.035;
        int base=role==CORNER || role==BELL?9:3;
        return p.y0()+max(base,min(height-4,(int)(height*slope)+chip));
    }
    private static int height(BlockPos roof,CastleCollapse.Part[] parts,int x,int z) {
        int top=court(roof,x,z);
        for(var p:parts) {
            int r=role(p);
            if(r<CORNER || r>KEEP || x<p.x0() || x>p.x1() || z<p.z0() || z>p.z1()) continue;
            top=max(top,tower(p,x,z,r));
        }
        return top;
    }
    // Sample one attachment per bridge end. Never trace individual rows across the span.
    private static boolean stone(ServerLevel level,boolean east,int along,int across,int y) {
        int x=east?along:across,z=east?across:along;
        var chunk=CastleRuin.loaded(level,ChunkPos.asLong(x>>4,z>>4));
        if(chunk==null) return false;
        var pos=new BlockPos(x,y,z);
        var state=chunk.getBlockState(pos);
        return CastleRuin.material(state) && state.isCollisionShapeFullBlock(level,pos);
    }
    private static void bridge(ServerLevel level,BlockPos roof,CastleCollapse.Part[] parts,CastleCollapse.Part p,
                               ChunkPos chunk,int[] skyline) {
        boolean east=p.x1()-p.x0()>p.z1()-p.z0();
        int span=east?p.x1()-p.x0()+1:p.z1()-p.z0()+1;
        int transverse=east?(p.z0()+p.z1())>>1:(p.x0()+p.x1())>>1;
        // Keep only short cantilevers tied into surviving walls. Never leave a free midspan.
        for(int side:new int[]{1,-1}) {
            int end=east?(side>0?p.x0():p.x1()):(side>0?p.z0():p.z1());
            int start=east?chunk.getMinBlockX():chunk.getMinBlockZ();
            if(end<start-13 || end>start+28) continue;
            if(!stone(level,east,end-side,transverse,p.y0()+1)
                    && !stone(level,east,end-side,transverse,p.y0())) continue;
            int wall=height(roof,parts,east?end-side:transverse,east?transverse:end-side);
            if(wall<p.y0()+1) continue;
            for(int w=transverse-3;w<=transverse+3;w++) {
                int length=max(1,min(12,span/4)+hash(end,w)%4-2);
                for(int i=0;i<length;i++) {
                    int x=(east?end+i*side:w)-chunk.getMinBlockX();
                    int z=(east?w:end+i*side)-chunk.getMinBlockZ();
                    if(x<0 || x>=16 || z<0 || z>=16) continue;
                    int cap=p.y0()+(i==0?5:i+2<length?2:1);
                    skyline[z*16+x]=max(skyline[z*16+x],min(cap,wall));
                }
            }
        }
    }
    static int[] profile(ServerLevel level,CastleRuin.Site site,ChunkPos chunk,CastleCollapse.Part[] local) {
        int[] skyline=new int[256];
        // Skip all non-tower pieces in the inner loop.
        var towers=java.util.Arrays.stream(local).filter(p->role(p)>=CORNER && role(p)<=KEEP)
                .toArray(CastleCollapse.Part[]::new);
        for(int i=0;i<256;i++) skyline[i]=height(site.roof,towers,
                chunk.getMinBlockX()+(i&15),chunk.getMinBlockZ()+(i>>4));
        for(var p:local) if(role(p)==BRIDGE) {
            // The actual abutment can lie just across a chunk boundary.
            var ends=site.parts.stream().filter(a->role(a)>=CORNER && role(a)<=KEEP
                    && a.x1()>=p.x0()-1 && a.z1()>=p.z0()-1 && a.x0()<=p.x1()+1
                    && a.z0()<=p.z1()+1).toArray(CastleCollapse.Part[]::new);
            bridge(level,site.roof,ends,p,chunk,skyline);
        }
        return skyline;
    }
}
