package dev.twf.finalboss.boss;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Camera-relative conjurations. All distances and phases come from server attack landmarks. */
final class Conjuration {
    private static final Vec3 X=new Vec3(1,0,0), Y=new Vec3(0,1,0), Z=new Vec3(0,0,1);
    private static final int WHITE=0xfff9ec, GOLD=0xffc354, ICE=0x84eeff, IRIS=0xb580ff,
            MINT=0x69ffbd, INK=0x231840, RED=0xff463d;
    private static final int[] BOTH={-1,1};
    private final KnightClient.Mesh m;
    private final Radiance glow;
    private final double t, alpha;
    private final int c;

    private Conjuration(KnightClient.Mesh m,Radiance glow,float time,double alpha,int color) {
        this.m=m;
        this.glow=glow;
        this.t=time;
        this.alpha=alpha;
        this.c=color;
    }

    static void draw(KnightClient.Mesh m,Radiance glow,Fx.Shape s,Vec3 a,Vec3 b,float time,double alpha) {
        if (alpha<=0) return;
        Conjuration v=new Conjuration(m,glow,time,alpha,s.color());
        double w=s.width();
        switch(s.kind()) {
            case SPEARS -> v.volley(a,b,w);
            case DIVE -> {
                v.dive(a,b,abs(s.color())*.1,w);
                if(s.color()<0) v.crossTips(b,w);
            }
            case SHADE -> v.shade(a,b,w);
            case THORNS -> v.thorns(a,b,w);
            case WIND -> v.wind(a,w);
            case CLOCK -> v.clock(a,w);
            case FLAG -> v.flag(a,w);
            case ORB -> v.shield(a,w);
            case SIGIL -> v.sigil(a,w);
            case LANCE -> v.channel(a,b,w);
            case WING -> v.wing(a,b,w);
            case SPIRAL -> v.spiral(a,(int)w);
            case FAN -> new Conjuration(m,glow,time,alpha,Barrage.tint(s.color()>>>8))
                    .shards(a,w,s.color()&255,s.color()>>>8);
            case FEATHERS -> v.feathers(a,b,s.color()&255,s.color()>>>8,w);
            case PRISM -> PrismArt.draw(m,glow,s,a,b,time,alpha);
            case QUAKE -> HoofQuakeArt.draw(m,glow,s,a,time,alpha);
            case SALVO -> new Conjuration(m,glow,time,alpha,Barrage.Moon.TINT)
                    .salvo(a,b,s.color(),w);
            default -> {}
        }
    }

    private static Vec3 polar(double a,double r) {
        return new Vec3(cos(a)*r,0,sin(a)*r);
    }

    private static double frac(double x) { return x-floor(x); }

    private int ink(int color,double opacity) {
        return ((int)(255*min(1,alpha*opacity))<<24)|(color&0xffffff);
    }

    private void line(Vec3 a,Vec3 b,double width,int color,double opacity) {
        m.beam(a,b,width,ink(color,opacity));
    }

    // Bevelled four-sided point with a contrasting cutting edge.
    private void point(Vec3 root,Vec3 end,Vec3 side,Vec3 ridge,int edge,int face,double light) {
        Vec3 l=root.add(side),r=root.subtract(side),top=root.add(ridge),back=root.subtract(ridge);
        m.quad(l,top,end,end,ink(edge,light));
        m.quad(top,r,end,end,ink(face,light));
        m.quad(r,back,end,end,ink(edge,light));
        m.quad(back,l,end,end,ink(face,light));
    }

    private static int tint(int a,int b,double u) {
        int r=(int)((a>>16&255)*(1-u)+(b>>16&255)*u);
        int g=(int)((a>>8&255)*(1-u)+(b>>8&255)*u);
        int blue=(int)((a&255)*(1-u)+(b&255)*u);
        return (r<<16)|(g<<8)|blue;
    }

    // Contiguous tapered core plus one additive feather. The tangent follows the projectile,
    // and the broad face turns toward the camera so the filament survives a glancing view.
    private void wake(Vec3 a,Vec3 b,Vec3 bend,Vec3 flutter,double radius,double phase,
                      int hot,int cold,int steps,double power) {
        if (a.dot(glow.look)<.12 && b.dot(glow.look)<.12) return;
        Vec3 axis=b.subtract(a);
        if(axis.lengthSqr()<.0025) return;
        Vec3 face=axis.cross(a).normalize();
        if(face.lengthSqr()<.01) face=glow.left;
        Vec3 last=a,edge=face.scale(radius);
        double previousStrength=power*alpha;
        int previousColor=hot;
        for(int j=1;j<=steps;j++) {
            double v=j/(double)steps,u=1-v;
            double flow=phase-v*7.3;
            Vec3 p=a.add(axis.scale(v)).add(bend.scale(v*(1.23-.45*v)))
                    .add(flutter.scale(v*(sin(flow)+.22*sin(flow*2.3))));
            double width=radius*u*(1+.23*sin(flow));
            Vec3 rim=face.scale(width);
            double blend=(j-.6)/steps;
            int color=hot==WHITE ? (blend<.42?tint(hot,c,blend/.42):tint(c,cold,(blend-.42)/.58))
                    : tint(hot,cold,blend);
            double strength=power*alpha*(1-v*v);
            glow.stroke(last,p,edge,rim,previousColor,color,previousStrength,strength);
            if(glow.intensity>0 && glow.spread>0) {
                double k=3.6*glow.spread;
                glow.stroke(last,p,edge.scale(k),rim.scale(k),previousColor,color,
                        previousStrength*.35*glow.intensity,strength*.35*glow.intensity);
            }
            previousStrength=strength;previousColor=color;
            last=p;
            edge=rim;
        }
    }

    private void muzzle(Vec3 tip,Vec3 axis,Vec3 side,double scale,double length,
                        double power,double travel,double seed,double fade) {
        boolean fired=travel>=0;
        boolean blue=(c&255)>(c>>16&255);
        int cold=blue?0x5b37ff:0xfb3520;
        Vec3 up=axis.cross(side);
        double phase=t*.44+seed;
        double flash=fired?fade*max(0,1-travel/3.2):power*power*.32;
        Vec3 butt=tip.subtract(axis.scale(length));
        if(fired) {
            double reach=min(travel,(8.3+2.7*cos(seed)+.82*sin(phase*.52))*scale)*fade;
            Vec3 back=new Vec3(-axis.x,0,-axis.z).normalize();
            double rise=min(1,reach*.27)*scale;
            // Different lengths and wave speeds keep the long core and the two shreds separated.
            wake(butt,butt.add(back.scale(reach)),Y.scale(rise*(.63+.47*cos(seed))),
                    Y.scale(.21*rise),.129*scale,phase,WHITE,cold,12,.91);
            for(int s:BOTH) {
                Vec3 root=butt.add(side.scale(.055*s*scale));
                double span=reach*(s==1?.81:.59);
                Vec3 bend=side.scale(.217*s*rise).add(0,rise*(s==1?.83:-.23),0);
                wake(root,root.add(back.scale(span)),bend,Y.scale(.179*rise),
                        .052*scale,phase+s*2.17,c,cold,7,.72);
            }
        }
        if(flash>.025) glow.star(butt,.81*scale,c,alpha*flash);
        if(fired && travel>1) {
            Vec3 back=new Vec3(-axis.x,0,-axis.z).normalize();
            // Thin particles shed at the head rather than a second broad band behind the shaft.
            for(int j=0;j<7;j++) {
                double v=frac(seed*2.73+j*.617+t*.068), q=j*2.4+seed;
                double span=min(travel,8+2.3*cos(q));
                Vec3 mote=tip.add(back.scale(v*span)).add(side.scale((.11+.29*v)*sin(q)))
                        .add(0,(.26+.77*v)*cos(q)+.66*v,0);
                double heat=sin(PI*v)*alpha*fade;
                glow.beam(mote,mote.add(back.scale(.29+.86*v)),.075,j%2==0?WHITE:c,heat*.93);
                if(j%3==0) glow.star(mote,.119,c,heat);
            }
        }
        // Helical pressure front winds toward the point before release, then peels off behind it.
        Vec3 previous=null;
        double radius=scale*(fired?.279:.32-.162*power);
        int steps=fired?11:9;
        for(int j=0;j<=steps;j++) {
            double u=(double)j/steps;
            double angle=(fired?-phase:phase)+u*PI*(fired?2.15:2.79);
            double d=fired?.84+u*min(length+travel*.27,6.2*scale):1.25*scale+u*(length-1.25*scale);
            double radial=radius*(.68+.32*sin(PI*u));
            Vec3 p=tip.subtract(axis.scale(d)).add(side.scale(radial*cos(angle))).add(up.scale(radial*sin(angle)));
            if(previous!=null) {
                double light=(fired?.52:.27+.46*power)*sin((u-.5/steps)*PI);
                glow.beam(previous,p,scale*(.076+.049*flash),j<4?WHITE:c,light*alpha*fade);
            }
            previous=p;
        }
        for(int j=0;j<3;j++) {
            double u=frac(t*(fired?.092:.05)+seed+.37*j);
            double q=seed+j*2.41,radial=scale*(.08+.21*(fired?u:1-u));
            Vec3 off=side.scale(radial*sin(q)).add(up.scale(2*radial*cos(q)));
            Vec3 p=fired?butt.add(off).subtract(axis.scale(u*min(4.7*scale,travel*.72)))
                    :butt.lerp(tip,u*.8).add(off);
            double size=fired?min(.67*scale,travel*.22):.19*scale;
            glow.beam(p,p.add(axis.scale(fired?-size:size)),.058*scale,
                    j==0?WHITE:c,alpha*fade*sin(PI*u)*(.71+.26*power));
        }
    }

    static void pin(KnightClient.Mesh m,Radiance glow,Vec3 tip,Vec3 axis,int color,float time,double alpha) {
        Vec3 side=axis.cross(abs(axis.y)>.95?Z:Y).normalize();
        new Conjuration(m,glow,time,alpha,color).spear(tip,axis,side,.90,3.4,.48*sin(time*.19),1,true);
    }

    static void flyingVolley(KnightClient.Mesh m,Radiance glow,Vec3 a,Vec3 b,int color,
                             float time,double advance,double fade) {
        if(fade<=0) return;
        new Conjuration(m,glow,time,fade,color).volley(a,b,1.2+advance);
    }

    // Only the outermost stretch sheds fragments. Each one starts on the moving shaft
    // and peels away heel first, carrying the direction and colour of its own lance.
    private void shed(Vec3 tip,Vec3 axis,Vec3 side,double length,double seed) {
        for(int j=0;j<5;j++) {
            double along=(j+.5)/5,delay=.32*(1-along);
            double u=(1-alpha-delay)/(1-delay);
            if(u<=0) continue;
            double a=seed*2.17+j*2.4,light=.81*sin(PI*u);
            Vec3 drift=side.scale(.68*cos(a)).add(0,1.32*sin(a)+.41,0);
            Vec3 p=tip.subtract(axis.scale(along*length+u*(1.4+.76*cos(a))))
                    .add(drift.scale(u)).add(0,-.92*u*u,0);
            Vec3 end=p.subtract(axis.scale(.42+.82*u)).subtract(drift.scale(.16));
            glow.beam(p,end,.16,c,light);
            glow.disc(p,.34,j%2==0?c:WHITE,light);
        }
    }

    private void rowLance(Vec3 p,Vec3 forward,Vec3 across,int i,double crest,double step,
                          double power,double travel) {
        boolean flying=travel>=0;
        double seed=i*1.733+crest*.75;
        double phase=seed+t*.127;
        double height=SpearFlight.height(i,crest);
        double pull=flying?0:(1.-power)*.95;
        // Pitch the charging rack up at the heel to show its profile even head-on.
        double pitch=flying?.19+.059*crest:.326+.139*crest+.18*pull;
        Vec3 axis=forward.add(0,-pitch,0).normalize();
        Vec3 tip=p.add(0,height+pull*(.38+.092*sin(phase)),0).subtract(forward.scale(pull));
        double scale=min(1.12,step*1.18)*(.70+.30*power);
        double length=(3.17+1.36*power+.7*crest+.54*cos(seed))*scale;
        double spin=.36*sin(phase)+.31;
        spear(tip,axis,across,scale,length,spin,power,flying);
        muzzle(tip,axis,across,scale,length,power,travel,seed,flying?alpha:1);
        if(flying && alpha<1) shed(tip,axis,across,length,seed);
    }

    /** The point itself is the hit front. The shaft, quillons and wake all stay behind it. */
    private void spear(Vec3 tip,Vec3 axis,Vec3 side,double scale,double length,double spin,
                       double heat,boolean flying) {
        Vec3 up=axis.cross(side).normalize();
        Vec3 blade=side.scale(cos(spin)).add(up.scale(sin(spin)));
        Vec3 ridge=axis.cross(blade);
        Vec3 collar=tip.subtract(axis.scale(1.56*scale)), butt=tip.subtract(axis.scale(length));
        Vec3 broad=blade.scale(.241*scale),fine=ridge.scale(.111*scale);
        Vec3 rear=collar.subtract(axis.scale(.35*scale));
        int metal=(c>>8&255)>(c>>16&255)?0x385890:0x973d24;
        point(collar,tip,broad,fine,c,metal,.97);
        point(collar,rear,broad,fine,metal,INK,1);
        line(rear,butt,.122*scale,INK,1);
        for(int sign:BOTH) {
            Vec3 crest=collar.add(fine.scale(sign));
            Vec3 guard=rear.add(blade.scale(.368*scale*sign)).add(axis.scale(.691*scale));
            Vec3 base=rear.add(blade.scale(.081*scale*sign));
            line(tip,crest,.047*scale,WHITE,1);
            line(crest,rear,.044*scale,c,1);
            point(base,guard,blade.scale(.088*scale),fine.scale(.64),c,metal,.95);
            line(base,guard,.034*scale,WHITE,.9);
            Vec3 rail=ridge.scale(.073*scale*sign);
            line(rear.add(rail),butt.add(rail),.031*scale,c,.96);
        }
        Vec3 fin=butt.add(axis.scale(.39*scale));
        point(fin,butt.subtract(axis.scale(.37*scale)),blade.scale(.137*scale),
                ridge.scale(.125*scale),metal,c,.96);
        glow.beam(tip,rear,.179*scale,c,alpha*(.32+.42*heat));
        glow.star(collar,.28*scale,c,alpha*(.36+.57*heat));
        glow.disc(tip,.38*scale,c,.45*alpha*heat);
        if(!flying) {
            Vec3 spark=butt.lerp(collar,frac(t*.056+spin));
            glow.star(spark,.155*scale,WHITE,alpha*.91);
        }
    }

    private void volley(Vec3 a,Vec3 b,double w) {
        Vec3 span=b.subtract(a);
        double len=span.length();
        if(len<.05) return;
        Vec3 across=span.normalize(),forward=abs(span.x)>abs(span.z)?Z:X.reverse();
        double power=min(1,abs(w));
        boolean flying=abs(w)>1.05,low=w<0;
        double travel=flying?max(0,abs(w)-1.2):-1;
        int count=low?max(1,(int)ceil(len/.87)):SpearFlight.count(len);
        double step=len/count;
        for(int i=0;i<count;i++) {
            double u=(i+.5)/count,crest=sin(PI*u);
            Vec3 p=a.lerp(b,u);
            if(low) {
                // A broken row of burning horseshoes, below the jump threshold.
                Vec3 hoof=p.add(0,.19+.055*cos(i*1.75+t*.33),0);
                Vec3 prev=null;
                for(int j=0;j<=9;j++) {
                    double phase=(j/9.-.5)*PI*1.46;
                    Vec3 pos=hoof.add(across.scale(.383*step*sin(phase))).add(forward.scale(.41*cos(phase)-.36));
                    if(prev!=null) {
                        line(prev,pos,.116,c,.95);
                        line(prev.add(0,.057,0),pos.add(0,.057,0),.039,WHITE,.89);
                    }
                    if(j==0 || j==9) {
                        double reach=flying?min(travel,1.26+.58*cos(i+j+t*.25)):.34*power;
                        Vec3 tail=pos.subtract(forward.scale(reach));
                        wake(pos,tail,across.scale((j==0?.085:-.085)*step),Y.scale(.069),.059,
                                i+j+t*.4,WHITE,c,4,.89);
                    }
                    prev=pos;
                }
                glow.disc(hoof,.51,c,alpha*(.18+.42*power));
                glow.beam(hoof.subtract(across.scale(step*.49)),hoof.add(across.scale(step*.49)),.27,c,.56*alpha);
                continue;
            }
            rowLance(p,forward,across,i,crest,step,power,travel);
        }
    }

    // Keep the inscribed tiles inside the existing warning edge, even when they rise.
    private void tile(Vec3 center,Vec3 radial,double size,double lift,int rune,int hue,double light) {
        Vec3 p=center.add(0,.035+size*(.18+lift),0);
        if(p.dot(glow.look)<.1 || p.lengthSqr()>64*64) return;
        double a=alpha*light*min(1,max(0,p.length()-.81));
        if(a<.03) return;
        Vec3 x=radial.cross(Y),y=radial.scale(cos(lift)).add(0,sin(lift),0);
        TowerMasonry.brick(m,p,x.scale(size),y.scale(size*.82),x.cross(y).scale(size*.16),rune,hue,a);
    }

    // A tightening vortex of feather tips descends along the actual dive axis.
    private void dive(Vec3 source,Vec3 impact,double radius,double charge) {
        double power=.28+.72*charge;
        Vec3 top=source.lerp(impact,.125);
        glow.star(top,.72,ICE,alpha);
        glow.beam(source,impact,.19,GOLD,.61*alpha);
        for(int i=0;i<12;i++) {
            double angle=i*PI/6+t*.035;
            Vec3 out=polar(angle,radius),end=impact.add(out);
            Vec3 head=end.add(0,.11+.24*(1-charge),0);
            Vec3 tangent=polar(angle+PI/2,.11+.09*charge);
            Vec3 root=head.add(polar(angle-.8,-.41)).add(0,.45+.51*charge,0);
            int tint=i%2==0?GOLD:IRIS;
            Vec3 normal=polar(angle+PI/12,1);
            tile(impact.add(normal.scale(radius*.76)),normal,.33,.56*(1-charge),i,tint,power);
            point(root,head,tangent,out.scale(.024),tint,WHITE,power);
            glow.beam(root,head,.17,tint,alpha*power);
            glow.star(head,.25,tint,alpha*power);
            Vec3 prev=top;
            for(int j=1;j<=12;j++) {
                double f=j/12.,rot=angle+2*(1-f);
                Vec3 p=top.lerp(impact,f).add(polar(rot,radius*f*(.71+.29*f)));
                double strength=pow(.5+.5*cos((f-t*.046)*PI*2),3);
                glow.beam(prev,p,.15+.13*strength,tint,alpha*power*(.16+.57*strength));
                prev=p;
            }
            glow.beam(end,impact.add(polar(angle+PI/6,radius)),.17,tint,alpha*power*.58);
        }
    }

    // Four stationary bearings inside the rotating crown. Their short blades
    // gather at the lip of the crater, ready to split off when the rider lands.
    private void crossTips(Vec3 impact,double charge) {
        double power=.62+.38*charge, spark=frac(t*.21);
        for(int i=0;i<4;i++) {
            Vec3 axis=polar(i*PI/2,1), side=axis.cross(Y);
            Vec3 heel=impact.add(axis.scale(1.72)).add(0,.14,0);
            Vec3 root=impact.add(axis.scale(2.6)).add(0,.23+.19*charge,0);
            Vec3 head=impact.add(axis.scale(3.55+.86*charge)).add(0,.13,0);
            point(root,head,side.scale(.31*power),Y.scale(.14),GOLD,WHITE,power);
            glow.beam(heel,head,.4*power,GOLD,alpha*power);
            glow.star(root.lerp(head,spark),.43,WHITE,alpha*power*(1-spark));
            for(int sign:BOTH) {
                Vec3 barb=root.add(side.scale(sign*.48)).add(0,.11,0);
                line(barb,root.lerp(head,.58),.061,GOLD,power);
                glow.beam(barb,root.lerp(head,.58),.19,GOLD,alpha*power);
            }
        }
    }

    private void shade(Vec3 a,Vec3 b,double w) {
        Vec3 span=b.subtract(a);
        Vec3 side=abs(span.z)>abs(span.x)?X:Z;
        boolean lunar=abs(span.x)>abs(span.z);
        Vec3 source=SpiritTrail.emitter(a.lerp(b,.5).add(glow.eye),lunar);
        if(source!=null) source=source.subtract(glow.eye);
        int n=max(8,min(84,(int)ceil(span.length()*1.6)));
        for(int s:BOTH) {
            Vec3 edge=a.add(side.scale(s*abs(w)*.5)).add(0,.048,0);
            if(source!=null) {
                int tint=lunar?ICE:GOLD;
                double angle=lunar?(s<0?3.74:4.57):(s<0?3.71:5.71);
                Vec3 rim=source.add(side.scale(1.86*cos(angle))).add(0,1.86*sin(angle),0);
                for(int j=0;j<=6;j++) {
                    Vec3 hit=edge.add(span.scale(j/6.));
                    Vec3 beam=rim.lerp(hit,frac(t*.049+j*.344));
                    glow.beam(rim,hit,j%3==0?.142:.51,tint,alpha*(j%3==0?.41:.081));
                    glow.beam(beam,beam.lerp(hit,.11),.143,tint,.65*alpha);
                    glow.star(beam,.089,tint,.76*alpha);
                }
            }
            Vec3 prev=edge;
            for(int i=1;i<=n;i++) {
                double u=(double)i/n,phase=u*29-t*.16;
                Vec3 pos=edge.add(span.scale(u));
                line(prev,pos,.043,c,.88);
                glow.beam(prev,pos,.21,c,alpha*(.42+.21*cos(phase)));
                if(i%3==0) {
                    Vec3 feather=pos.subtract(span.scale(1.25/n)).add(side.scale(-s*.32)).add(0,.29+.13*cos(phase),0);
                    Vec3 barb=feather.subtract(span.scale(.76/n)).add(side.scale(-s*.32)).add(0,.077,0);
                    m.quad(prev,pos,feather,barb,ink(c,.29));
                    line(pos,feather,.031,WHITE,.69);
                    glow.star(feather,.104,c,.73*alpha);
                }
                prev=pos;
            }
        }
        // Specks drift across the interior in the direction of the moving refuge.
        for(int i=0;i<17;i++) {
            double u=frac(t*.026+i*.618);
            Vec3 p=a.lerp(b,frac(.377*i+.5)).add(side.scale(w*(u-.5))).add(0,.12+.23*sin(PI*u),0);
            glow.beam(p,p.subtract(side.scale(signum(w)*.29)),.076,c,.53*alpha*sin(PI*u));
            glow.star(p,.098,c,.75*alpha*sin(PI*u));
        }
    }

    private void thorns(Vec3 a,Vec3 b,double growth) {
        Vec3 d=b.subtract(a);
        boolean open=d.horizontalDistanceSqr()>.001;
        double start=atan2(d.z,d.x)+(open?PI/6:0);
        int links=open?25:30;
        Vec3 last=null;
        for(int j=0;j<=links;j++) {
            double q=start+j*(PI/15);
            Vec3 n=polar(q,1),across=n.cross(Y);
            Vec3 root=a.add(n.scale(3)),knot=root.add(0,growth*(.85+.16*cos(q*9+t*.095)),0);
            Vec3 crown=root.add(0,growth*(2.03+.44*sin(3.7*j)),0).subtract(n.scale(.43*growth));
            boolean end=open&&(j==0||j==links);
            int color=end?MINT:c;
            if(last!=null) {
                line(last,knot,.103,INK,.99);
                glow.beam(last,knot,.16,c,.61*alpha);
            }
            if(j<links||open) {
                point(root,knot,n.scale(.16),across.scale(.124),IRIS,INK,1);
                point(knot,crown,n.scale(.097),across.scale(.117),color,INK,.92);
                line(knot,crown,.024,WHITE,.8);
                if(!end) {
                    Vec3 hook=knot.add(across.scale(.279)).add(0,.36*growth,0);
                    point(knot,hook,n.scale(.106),Y.scale(.073),color,INK,.97);
                }
                if(end || j%3==0) glow.star(crown,.211,color,.82*alpha);
            }
            last=knot;
        }
    }

    private void wind(Vec3 a,double r) {
        int spikes=min(64,(int)ceil(r*2));
        for(int j=0;j<spikes;j++) {
            Vec3 root=a.add(-r+2*r*(j+.5)/spikes,0,r-1);
            Vec3 spike=root.add(0,1.44+.27*cos(t*.16+j*1.9),-.65);
            point(root,spike,X.scale(.361),Z.scale(.343),RED,0x60204e,.97);
            glow.beam(root,spike,.19,RED,alpha*.81);
            glow.disc(root,.51,RED,alpha*.53);
        }
        for(int i=0;i<32;i++) {
            double u=frac(t*.031+i*.7143);
            double x=(2*frac(i*.618+.12)-1)*(r-1),z=-r+u*(2*r-1);
            Vec3 prev=null;
            for(int j=0;j<9;j++) {
                double phase=.7*j+t*.14+i;
                Vec3 p=a.add(x-.084*j,.29+frac(i*.379)*1.77+.165*sin(phase),max(-r,z-.534*j));
                if(j>0) glow.beam(prev,p,.104-j*.009,c,alpha*(.77-j*.083)*sin(PI*u));
                else glow.disc(p,.163,c,.42*alpha*sin(PI*u));
                prev=p;
            }
        }
    }

    private void clock(Vec3 a,double r) {
        glow.ring(a,r,.076,c,alpha*.58);
        glow.ring(a,.84,.118,c,alpha*.87);
        for(int i=0;i<60;i++) {
            boolean hour=i%5==0;
            Vec3 v=polar(PI*i/30,1);
            Vec3 root=a.add(v.scale(r-.08));
            Vec3 end=root.subtract(v.scale(hour?1.28:.375));
            if(hour) {
                tile(root.subtract(v.scale(1.97)),v,.55,.09,i/5,c,.91);
                point(root,end,v.cross(Y).scale(.216),Y.scale(.084),WHITE,c,.94);
                glow.star(root,.267,c,alpha*.89);
                glow.beam(root,end,.148,c,.64*alpha);
            } else line(root,end,.06,c,.74);
        }
        for(int i=0;i<4;i++) {
            double theta=t*.044+i*PI*.5;
            Vec3 prev=a.add(polar(theta,1.47));
            for(int j=1;j<=7;j++) {
                Vec3 p=a.add(polar(theta+.131*j,1.47));
                line(prev,p,.053,c,.84);
                prev=p;
            }
        }
        glow.star(a.add(0,.286,0),.62,c,.87*alpha);
    }

    private void flag(Vec3 a,double progress) {
        Vec3 top=a.add(0,3.55,0);
        line(a,top,.177,INK,1);
        line(a,a.lerp(top,progress),.207,c,.95);
        glow.beam(a,a.lerp(top,progress),.264,c,.67*alpha);
        point(top,top.add(0,.66,0),X.scale(.151),Z.scale(.15),GOLD,WHITE,1);
        glow.star(top,.41,c,alpha);
        Vec3 last=top,foot=top.add(0,-1.64,0);
        for(int i=1;i<=16;i++) {
            double u=i/16.,phase=u*8-t*.28;
            Vec3 p=top.add(2.06*u,u*(.123*sin(phase)-.25),u*.34*cos(phase));
            Vec3 q=p.add(0,-1.64+u*.33+.35*max(0,(i-13)/3.),0);
            int silk=cos(phase)>0?0xa2255d:0x6c2053;
            m.quad(last,foot,q,p,ink(silk,.97));
            line(last,p,.061,GOLD,.96);
            line(foot,q,.061,c,.98);
            if(i>=4&&i<=11) {
                double v1=.36*(1-abs(i-8)/4.),v2=.36*(1-abs(i-7)/4.);
                line(last.lerp(foot,.48-v1),p.lerp(q,.48-v2),.047,WHITE,.98);
                line(last.lerp(foot,.48+v1),p.lerp(q,.48+v2),.047,GOLD,.98);
            }
            last=p;foot=q;
        }
        glow.ring(a,.64,.096,c,.73*alpha);
    }

    private void shield(Vec3 a,double r) {
        Vec3 x=polar(t*.184,1),z=x.cross(Y);
        Vec3 y=Y.scale(.81).add(z.scale(.586));
        Vec3 hub=a.add(x.cross(y).scale(.276));
        Vec3 last=a.add(x.scale(r));
        for(int i=1;i<=16;i++) {
            double q=i*PI/8;
            Vec3 p=a.add(x.scale(cos(q)*r)).add(y.scale(sin(q)*r));
            m.quad(hub,last,p,hub,ink(i%2==0?0x4d438e:INK,.9));
            line(last,p,.081,c,1);
            glow.beam(last,p,.173,c,.71*alpha);
            if(i%4==0) {
                line(p,hub,.058,WHITE,.94);
                glow.star(p,.158,c,.77*alpha);
            }
            last=p;
        }
        // Follow four corners through their actual spin, including the stationary counter-shield.
        for(int k=0;k<4;k++) {
            double q=k*PI*.5;
            Vec3 previous=a.add(x.scale(r*cos(q))).add(y.scale(r*sin(q)));
            for(int j=1;j<=7;j++) {
                double u=j/7.,angle=t*.184-1.09*u;
                Vec3 oldX=polar(angle,1),oldY=Y.scale(.81).add(oldX.cross(Y).scale(.586));
                Vec3 p=a.add(oldX.scale(r*cos(q))).add(oldY.scale(r*sin(q))).add(0,-.091*u,0);
                glow.beam(previous,p,.138*(1.06-u),tint(WHITE,c,u),alpha*.72*(1.08-u));
                previous=p;
            }
        }
        glow.star(hub,.41,c,alpha);
    }

    private void sigil(Vec3 a,double w) {
        if(w<0) {
            spear(a,Y.reverse(),X,.83,3.39,t*.081,1,false);
            glow.ring(a,-w,.112,c,.94*alpha);
            glow.star(a.add(0,.53,0),.61,c,alpha);
            return;
        }
        if(w<1) {
            for(int i=0;i<6;i++) {
                Vec3 v=polar(i*PI/3+t*.11,1);
                point(a,a.add(v.scale(.786)),Y.scale(.151),v.cross(Y).scale(.126),c,WHITE,.97);
            }
            for(int sign:BOTH) point(a,a.add(0,.956*sign,0),X.scale(.238),Z.scale(.198),WHITE,c,.96);
            glow.star(a,.83,c,alpha);
            return;
        }
        glow.ring(a,w,.198,c,.96*alpha);
        glow.ring(a,.44,.118,c,.78*alpha);
        for(int i=0;i<6;i++) {
            Vec3 base=a.add(polar(i*PI/3+t*.023,w));
            double u=frac(i*.167+t*.037);
            Vec3 light=base.add(0,2.64*u,0);
            glow.beam(base,light,.157,c,.62*alpha*(1-u));
            glow.star(light,.186,c,alpha*(1-u));
            line(base,a.add(polar(i*PI/3+t*.023+.26,.79)),.046,c,.89);
        }
        glow.pool(a,w,c,.41*alpha);
    }

    private void channel(Vec3 a,Vec3 b,double w) {
        Vec3 axis=b.subtract(a).normalize();
        if(axis.lengthSqr()<.5) return;
        Vec3 x=axis.cross(abs(axis.y)>.93?X:Y).normalize(),y=axis.cross(x);
        line(a,b,w*.042,WHITE,.9);
        glow.beam(a,b,w*.232,c,alpha*.86);
        int n=max(26,min(90,(int)(a.distanceTo(b)*2)));
        for(int s:BOTH) {
            Vec3 prev=a;
            for(int j=1;j<=n;j++) {
                double u=(double)j/n,q=u*PI*5-t*.26;
                double r=s*(.08+.32*w)*sin(PI*u);
                Vec3 p=a.lerp(b,u).add(x.scale(r*cos(q))).add(y.scale(r*sin(q)));
                glow.beam(prev,p,.091*w,c,alpha*.61);
                if(j%8==0) glow.star(p,.132*w,c,.84*alpha);
                prev=p;
            }
        }
        glow.star(b,.48*w,c,.86*alpha);
    }

    private void wing(Vec3 a,Vec3 b,double w) {
        Vec3 rear=w>0?Z.reverse():X.reverse();
        Vec3 drift=rear.scale((1-abs(w))*frac(t));
        a=a.add(drift);
        b=b.add(drift);
        double span=a.distanceTo(b),bend=min(1.21,span*.275);
        int n=max(8,min(42,(int)ceil(span*2)));
        Vec3 prev=a,back=a.add(rear.scale(.64)).add(0,.13,0);
        for(int i=1;i<=n;i++) {
            double u=(double)i/n,f=u*u;
            Vec3 p=a.lerp(b,u).add(rear.scale(bend*f)).add(0,.72*f,0);
            Vec3 heel=p.add(rear.scale(.64*(1-f))).add(0,.13*(1-f),0);
            m.quad(prev,p,heel,back,ink(c,.53));
            line(prev,p,.067,WHITE,.98);
            glow.beam(prev,p,.271,c,.84*alpha);
            glow.beam(back,heel,.095,c,.64*alpha);
            if(i%3==0||i==n) {
                double length=.91+1.16*(1-f)+.39*sin(t*.29+i);
                Vec3 end=heel.add(rear.scale(length));
                wake(heel,end,Y.scale(.25-.39*u),Y.scale(.12),.056,
                        t*.51+i,WHITE,c,5,.69);
            }
            prev=p;back=heel;
        }
        glow.star(a,.252,c,.71*alpha);
        glow.star(b.add(rear.scale(bend)).add(0,.72,0),.31,c,.82*alpha);
    }

    // Only the central crescent needs a separate path. The others inherit its release tick.
    private void salvo(Vec3 origin,Vec3 muzzle,int data,double age) {
        int left=(data>>>8)&255, right=data&255;
        Vec3 axis=Z, side=X;
        double elapsed=age+frac(t);
        for(int i=-left;i<=right;i++) {
            if(i==0) continue;
            Vec3 at=muzzle.add(side.scale(i*Barrage.Moon.PITCH));
            if(elapsed<0) {
                double u=1+elapsed/Barrage.Moon.LEAD;
                Vec3 head=origin.lerp(at,u), tail=origin.lerp(at,max(0,u-.105));
                glow.beam(tail,head,.096,c,.76*alpha);
                glow.disc(head,.27,c,.87*alpha);
                if(u>.58) {
                    double power=(u-.58)/.42;
                    glow.beam(at,at.add(axis.scale(power*1.15)),.17,c,power*.86*alpha);
                    glow.star(at,.31,c,power*alpha);
                }
                continue;
            }
            Vec3 p=at.add(axis.scale(age*Barrage.Moon.SPEED));
            double motion=(Barrage.Moon.SPEED+1);
            for(int sign:BOTH) wing(p,p.add(side.scale(sign*Barrage.Moon.WIDTH)),motion);
        }
    }

    // The first flight ends in a suspended seed. Barbs only open after it reaches the rim.
    private void feathers(Vec3 root,Vec3 aim,int r,int wing,double age) {
        double elapsed=age+frac(t),warm=ArrowBloom.RELEASE-ArrowBloom.LOCK;
        if(elapsed< -warm) return;
        int color=ArrowBloom.LIGHT;
        Vec3 base=PatternGeometry.direction(root,aim);
        double power=min(1,1+elapsed/warm);
        if(elapsed<0) glow.star(root,.3+power*.56,color,.93*alpha);
        for(int i=-wing;i<=wing;i++) {
            Vec3 dir=ArrowBloom.ray(base,r,i);
            if(elapsed<0) {
                Vec3 end=root.add(dir.scale((2.9)*power));
                glow.beam(root,end,.12,color,.84*power*alpha);
                glow.disc(end,.24,WHITE,.91*power*alpha);
            } else if(i!=0) {
                double run=elapsed*ArrowBloom.SPEED;
                Vec3 tip=root.add(dir.scale(run)),tail=root.add(dir.scale(max(0,run-(4.7))));
                KineticWake.dart(m,glow,tip,dir,false,color);
                glow.beam(tail,tip,.24,color,.57*alpha);
                glow.beam(tail,tip,.061,WHITE,.94*alpha);
            }
        }
    }

    private void spiral(Vec3 a,int tick) {
        // The color slot carries the arena radius. Mirror RangedCast's integer lifetime
        // before adding a fractional tick to the radius of each visible bullet.
        SpiritTrail.outerStars(glow,a,c,tick+frac(t));
        Vec3 source=a.add(0,1.3,0);
        glow.star(source,.79,IRIS,alpha);
        double beat=(tick+frac(t)-RangedCast.FIRST_STAR)/RangedCast.STAR_INTERVAL;
        double phase=RangedCast.starAngle(1,0,c)*max(0,min(beat,RangedCast.STAR_WAVES-1-beat));
        for(int i=0;i<RangedCast.starLanes(c);i++) {
            Vec3 v=polar(phase+RangedCast.starAngle(0,i,c),1);
            point(source,source.add(v.scale(i%2==0?.79:.52)),Y.scale(.119),
                    v.cross(Y).scale(.131),beat>=16?GOLD:ICE,IRIS,.87);
        }
        for(int wave=0;wave<RangedCast.STAR_WAVES;wave++) {
            int age=tick-RangedCast.starLaunch(wave);
            if(age<0||age>3*c) continue;
            double r=RangedCast.STAR_SPEED*(age+frac(t));
            for(int j=0;j<RangedCast.starLanes(c);j++) {
                double now=age+frac(t);
                Vec3 delta=RangedCast.starPoint(wave,j,c,now);
                Vec3 dir=delta.subtract(RangedCast.starPoint(wave,j,c,max(0,now-1))).normalize();
                Vec3 p=a.add(delta).add(0,1,0);
                int color=RangedCast.reverse(wave)?GOLD:(wave&1)==0?ICE:IRIS;
                // At long range use a short luminous streak and core, keeping all live hitboxes visible.
                if(p.lengthSqr()>24*24) {
                    glow.disc(p,.49,color,.93*alpha);
                    glow.beam(p,p.subtract(dir.scale(min(1.17,r))),.16,color,.81*alpha);
                    glow.disc(p,.21,WHITE,.98*alpha);
                    continue;
                }
                Vec3 side=dir.cross(Y).scale(.184);
                Vec3 heel=p.subtract(dir.scale(.26));
                point(p,p.add(dir.scale(.185)),side,Y.scale(.189),WHITE,color,.97);
                point(p,heel,side,Y.scale(.189),color,0x5234af,.92);
                glow.disc(p,.53,color,.76*alpha);
                double length=min(.71,max(0,r-.26));
                wake(heel,heel.subtract(dir.scale(length)),side.scale(.48),Y.scale(.051),
                        .053,t*.38+wave,color,0x6531df,3,.73);
            }
        }
    }

    private void shards(Vec3 a,double age,int lanes,int mode) {
        Vec3 center=a.add(0,.48,0);
        boolean echo=mode==Barrage.SECONDARY;
        for(int i=0;i<lanes;i++) {
            Vec3 d=polar(Barrage.shardAngle(lanes,i,echo),1);
            if(age<0) {
                if(echo) {
                    double u=1+(age+frac(t))/Barrage.ECHO_DELAY;
                    Vec3 a0=center.add(d.scale(.22+.4*u));
                    glow.beam(a0,a0.add(d.scale(.6+2.5*u)),.131,c,.88*alpha);
                    glow.disc(a0,.19,WHITE,alpha);
                    continue;
                }
                double power=(age+20)/20.;
                Vec3 rim=center.add(d.scale(.475)),next=center.add(polar(Barrage.shardAngle(lanes,i+1,false),.475));
                int iron=(i&1)==0?0x493042:0x633939;
                m.quad(rim,next,next.add(0,.216,0),rim.add(0,.216,0),ink(iron,.96));
                m.quad(rim,next,center.add(0,-.452,0),center.add(0,-.452,0),ink(iron,.97));
                m.quad(rim.add(0,.216,0),next.add(0,.216,0),
                        center.add(0,.443,0),center.add(0,.443,0),ink(iron,.97));
                line(rim.add(0,.215,0),rim,.046,c,.93);
                Vec3 start=a.add(d.scale(.55));
                for(int j=0;j<4;j++) {
                    Vec3 end=a.add(d.scale(.82+j*(.57+.95*power)));
                    glow.beam(start,end,.092+.051*power,c,(.71-j*.13)*alpha);
                    start=end.add(d.scale(.121));
                }
                glow.disc(rim,.29,c,alpha*(.41+.44*power));
            } else {
                Vec3 p=a.add(d.scale(RangedCast.SHARD_SPEED*(age+frac(t)))).add(0,.8,0);
                Vec3 side=d.cross(Y).scale(.148),top=Y.scale(.157);
                Vec3 tail=p.subtract(d.scale(.26));
                point(p,p.add(d.scale(.285)),side,top,c,mode==Barrage.PRIMARY?0x722537:0x393d89,.99);
                point(p,tail,side,top,WHITE,c,.97);
                line(p.add(side),p.add(top),.036,WHITE,.98);
                glow.disc(p,.52,c,.68*alpha);
                double length=min(1.59+.41*cos(t*.31+i),max(0,RangedCast.SHARD_SPEED*(age+frac(t))-.26));
                wake(tail,tail.subtract(d.scale(length)),Y.scale(-.17),side.scale(.51),
                        .081,t*.57+i,c,mode==Barrage.PRIMARY?0xf34219:0x6454fb,5,.91);
            }
        }
    }
}
