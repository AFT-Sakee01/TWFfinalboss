#version 150
in vec3 worldRay;
out vec4 fragColor;

uniform vec2 ClockFade;
uniform vec4 StormTint;  // world echo rgb, overall envelope
uniform vec4 StormClock; // synchronized cast tick, final phase, king, weapon bearing
uniform vec4 Aspect; // sun, moon, stars, echo; the unassigned fraction belongs to twilight.

const float PI = 3.14159265;
const vec3 IRIS = vec3(.44,.23,1.);
const vec3 AQUA = vec3(.18,.91,1.);
const vec3 GOLD = vec3(1.,.58,.21);
const vec3 MILK = vec3(.94,.92,1.);

float hash21(vec2 p) {
    vec3 q=fract(p.xyx*vec3(.1031,.103,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}

float mist(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    vec2 a=mix(vec2(hash21(i),hash21(i+vec2(0,1))),
               vec2(hash21(i+vec2(1,0)),hash21(i+1.)), f.x);
    return mix(a.x,a.y,f.y);
}

float cloud(vec2 p) {
    const mat2 warp=mat2(1.61,1.32,-1.32,1.61);
    float sum=.545*mist(p);
    p=warp*p+4.6;
    sum+=.27*mist(p);
    p=warp*p+3.2;
    return sum+.126*mist(p)+.059*mist(warp*p);
}

float sq(float x) { return x*x; }

float glint(vec2 p) {
    vec2 d=abs(p);
    return .84/(1.+dot(p,p)*30.)+max(0.,1.-length(d))/(1.+min(d.x,d.y)*41.);
}

vec3 stars(vec2 p,float t,float glow) {
    vec2 cell=floor(p);
    float h=hash21(cell);
    vec2 d=fract(p)-.18-.64*vec2(hash21(cell+13.8),hash21(cell-18.3));
    float pulse=.72+.28*sin(41.*h+t*(.67+h));
    float radius=.022+h*h*.052;
    float core=max(0.,1.-length(d)/radius);
    vec3 ink=mix(vec3(.42,.51,1.),MILK,h);
    if(h>.954 && glow>0.) {
        core+=glow*glint(d*3.5);
        ink=mix(AQUA,vec3(1.,.84,.65),fract(h*53.));
    }
    return ink*core*pulse;
}

// The background uses stereographic coordinates. No edge seam even above the zenith.
vec3 firmament(vec3 ray,float heading,float t) {
    float y=ray.y;
    vec3 dusk=vec3(.168,.113,.288)+Aspect.x*vec3(.125,.043,-.022)+Aspect.y*vec3(-.068,.054,.068);
    vec3 col=mix(dusk,vec3(.021,.019,.089),smoothstep(-.1,.45,y));
    if(y<-.13) return dusk;
    vec2 uv=ray.xz/(1.+y);
    float cover=smoothstep(-.12,.22,y);
    float neb=cloud(uv*5.5+vec2(.012*t,1.2));
    float dust=cloud(uv*25.+vec2(-.027*t,neb*2.));
    float lane=ray.y-.47-.31*ray.x+.07*ray.z+.48*(neb-.5);
    float veil=1./(1.+lane*lane*27.);
    vec3 gas=mix(IRIS,vec3(.28,.37,1.),smoothstep(.2,.8,neb));
    gas+=Aspect.z*vec3(.34,.003,.22)+Aspect.y*vec3(-.182,.184,.08);
    col+=cover*gas*(.19*neb+veil*sq(max(0.,dust+.75*neb-.44))*.84);
    col+=cover*(stars(uv*56.,t,1.)+stars(uv*138.+11.,t,.0)*(.3+veil*dust*1.23));

    // Thin curtains with soft upper falloff. Integer angular frequencies wrap at the meridian.
    float az=heading+.058*sin(heading*8.+t*.27)+.027*sin(heading*14.-t*.214);
    float band=y-.244-.143*sin(az*3.+1.22+t*.084)-.057*cos(az*7.+t*.17);
    float stream=.37+.63*mist(vec2(cos(az),sin(az))*83.+t*.20);
    float glow=exp(-abs(band)*(band<0.?46.:7.));
    float edge=exp(-abs(band)*170.)+.53*exp(-abs(band+.036+.014*cos(az*11.))*240.);
    vec3 hue=mix(IRIS,AQUA,.44+.38*cos(az*4.+t*.1));
    col+=cover*(1.-smoothstep(.66,.94,y))*hue*(.32*glow+.30*edge)*stream*(.59+Aspect.y*.4);
    return col;
}

float thread(float x,float width) {
    return 1.-smoothstep(width*.28,width,abs(x));
}

// A chain of bright nodes, with lines fading towards the middle of each segment.
vec3 chain(vec2 p,vec2 a,vec2 b,float t,float px) {
    vec2 d=b-a;
    float u=clamp(dot(p-a,d)/dot(d,d),0.,1.);
    float distanceToLine=length(p-a-d*u);
    float twinkle=.82+.18*sin(t*2.+a.x*17.);
    return mix(IRIS,MILK,.57)*thread(distanceToLine,px*.94)*(.56-.21*sin(u*PI))
            +(.56*MILK+.57*IRIS)*glint((p-a)*4.25)*twinkle;
}

vec3 constellation(vec2 p,float t,float px) {
    const vec2 A=vec2(-1.97,.04), B=vec2(-1.58,.64), C=vec2(-.67,1.41), D=vec2(.13,.86);
    const vec2 E=vec2(.69,1.22), F=vec2(1.37,.48), G=vec2(1.79,.71), H=vec2(2.52,.43);
    return chain(p,A,B,t,px)+chain(p,B,C,t,px)+chain(p,C,D,t,px)+chain(p,D,E,t,px)
          +chain(p,E,F,t,px)+chain(p,F,G,t,px)+chain(p,G,H,t,px)
          +glint((p-H)*3.1)*MILK;
}

// All the bodies share a set of drifting engraved circles. Their accents change with the aspect.
vec3 astrolabe(float r,float a,float t,float px,vec3 tint) {
    float sweep=a-.043*t;
    float engraving=thread(r-1.29,px*.96)*smoothstep(-.6,-.56,sin(sweep*4.))
                  +.47*thread(r-1.335,px*.92)*smoothstep(.43,.49,sin(sweep*4.))
                  +.47*thread(r-1.76,px)*smoothstep(.48,.56,cos(3.*a+t*.063));
    float ticks=thread(sin(48.*sweep),.39)*thread(r-1.33,.052);
    float points=abs(sin(sweep*6.));
    float mark=max(0.,1.-points*4.-abs(r-1.29)*6.);
    return (.31*engraving+.18*ticks)*tint+mark*vec3(1.,.77,.45);
}

vec3 eclipse(vec3 sky,vec2 p,float r,float angle,float t,float px,vec3 tint,float intensity) {
    vec2 direction=p/max(.03,r);
    float d=r-1.;
    float flare=cloud(direction*9.+t*.24+vec2(d*2.,-d*3.9));
    float hair=mist(direction*67.+t*.72-d*5.);
    float plasma=cloud(direction*27.+vec2(t*.63,-t*.26)+vec2(13.*d,7.*d));
    float thickness=.034+.27*flare*flare+.085*hair;
    float heat=exp(-max(0.,d)/thickness);
    float prominences=abs(d-(flare+plasma*.72-.44)*.17);
    float arc=exp(-prominences*68.)*max(0.,plasma-.25)*heat;
    vec3 outer=sky+tint*(heat*(.28+1.7*plasma*plasma)+1.45*arc+.141*exp(-abs(d)*2.2));
    vec3 shade=vec3(.009,.006,.032)+.045*tint*sq(min(r,1.));
    vec3 disk=mix(shade,outer,smoothstep(-px,px,d));
    float rim=thread(d-.011*(plasma-.46),px+.026);
    disk+=rim*(vec3(.94,.81,.57)+tint*.54)+tint*.64*exp(-abs(d)*28.);
    vec2 gem=p-vec2(cos(-.68+.084*t),sin(-.68+.084*t));
    disk+=mix(tint,MILK,.47)*glint(gem*1.41)*(1.15+intensity);
    return disk+astrolabe(r,angle,t,px,tint);
}

vec3 moon(vec3 sky,vec2 p,float r,float angle,float t,float px) {
    float mask=1.-smoothstep(1.-px,1.+px,r);
    float occlusion=length(p-vec2(.365,.315));
    float edge=smoothstep(.887-px,.887+px,occlusion);
    float corona=exp(-abs(1.-r)*5.2);
    float veil=cloud(p*vec2(2.1,4.)+vec2(t*.096,0.));
    float frost=cloud(p*9.3+veil*.39);
    vec3 col=mix(sky,vec3(.064,.064,.195)+vec3(.039,.119,.16)*veil,mask*.91);
    col+=AQUA*(.29*corona+.66*sq(veil))*exp(-max(0.,r-1.)*3.1);
    vec3 ice=mix(AQUA,MILK,smoothstep(.32,.81,frost));
    col=mix(col,ice+.33*corona,mask*edge);
    col+=AQUA*(.42*thread(r-1.,px*1.36)+mask*.68*exp(-abs(occlusion-.887)*21.));
    col+=MILK*glint((p-vec2(.83,-.536))*2.32);
    return col+astrolabe(r,angle,t,px,AQUA);
}

vec3 crown(vec3 sky,vec2 p,float r,float a,float t,float px) {
    float angle=.093*t;
    float axis=abs(sin(2.*(a-angle)));
    float petals=abs(sin(4.*(a-angle)));
    float longRays=1.-smoothstep(.956,1.,r*(1.+8.*axis));
    float shortRays=1.-smoothstep(.62,.66,r*(1.+2.35*petals));
    float faceted=step(0.,sin(8.*(a-angle)));
    vec3 col=sky+IRIS*(1.54*exp(-r*r*1.89)+.27*exp(-abs(r-1.)*7.));
    col+=mix(IRIS,MILK,.51+.42*faceted)*(longRays+shortRays*.68);
    col+=MILK*exp(-r*r*15.);
    col+=vec3(.89,.59,1.)*(.8*thread(r-.96,px*1.2)+.48*thread(r-.72,px));
    for(int i=0;i<7;i++) {
        float q=float(i)*2.*PI/7.+.125*t;
        vec2 star=p-.96*vec2(cos(q),sin(q));
        col+=mix(GOLD,MILK,.54)*glint(star*2.89);
    }
    return col+astrolabe(r,a,t,px,mix(IRIS,MILK,.47));
}

// Angularly continuous rift over the entire dimension. The front travels from the zenith
// to the canopy. Its outer edge splits on the second transition. No camera-space texture.
vec3 fracture(vec3 under,vec3 ray,float az) {
    float tick=StormClock.x;
    float second=step(120.,tick);
    float elapsed=tick-120.*second;
    float cycle=elapsed/mix(100.,40.,second);
    float hit=exp(-abs(cycle-1.)*8.);
    float deep=StormClock.y;
    vec3 tint=StormTint.rgb;
    float a=az-StormClock.w+.49*StormClock.z;
    float y=ray.y;
    float span=clamp(length(ray.xz),0.,1.);
    vec2 q=ray.xz/(1.19+max(-.3,y));
    float field=cloud(q*6.+vec2(.009*tick,StormClock.z));
    float vein=mist(q*37.+vec2(.021*tick,field*2.));
    float latitude=.34+.075*sin(3.*a+cycle*2.)+.12*(field-.5);
    float crest=latitude+.53*(1.-smoothstep(.0,.52,cycle));
    float broken=.48*sin(a*13.+field*3.+tick*.025)+.28*sin(31.*a)+.24*sin(a*75.+tick*.04);
    float scar=(y-crest)+(.054*broken+.026*(vein-.5))*span;
    float opening=.003+.038*smoothstep(.12,.8,cycle)*(.21+.79*field)+.025*hit;
    float border=abs(scar)-opening;
    float power=smoothstep(.11,.31,cycle)+.55*hit;
    vec3 sky=mix(under*.73,under*.34+tint*(.052+.41*field*field),smoothstep(-.13,.5,y));
    sky+=tint*exp(-abs(y-.04)*6.)*(.19+.15*hit+.07*deep);
    sky+=tint*power*(.6*exp(-abs(scar)*8.)+.19*exp(-abs(scar)*2.))*(.34+.9*vein);
    sky=mix(sky,vec3(.012,.005,.045),.86*(1.-smoothstep(-.003,.002,border))*power);
    sky+=(.39*vec3(1.)+.61*tint)*(.8+.29*vein)*exp(-abs(border)*175.)*power;
    float split=abs(y-crest-.151-.021*broken-.15*(field-.5));
    sky+=deep*power*tint*(.87*exp(-split*120.)+.27*exp(-split*15.));
    // Radial streamers are anchored to sky directions, never to the crosshair.
    float seams=sin(a*9.+broken*.74+field*1.75);
    float seams2=sin(a*17.-broken*.76+field*2.3);
    float fork=min(abs(seams),abs(seams2)+.09*(1.-deep));
    float height=smoothstep(-.03,.35,y)*(1.-smoothstep(.62,.93,y));
    sky+=tint*height*power*(.24*exp(-fork*4.)+.57*exp(-fork*49.))*(.42+field);
    return mix(under,sky,StormTint.w*smoothstep(-.17,.0,y));
}

void main() {
    float t=ClockFade.x;
    vec3 ray=normalize(worldRay);
    float az=atan(ray.x,-ray.z);
    vec3 sky=firmament(ray,az,t);
    if(StormTint.w>.001) sky=fracture(sky,ray,az);
    // One major body in the north-west and two smaller companions around the panorama.
    // Evaluate in a local tangent frame, so the sky follows world directions under FOV changes.
    float sector=floor((az+.572)/(2.*PI/3.)+.5);
    float local=az+.572-sector*2.*PI/3.;
    float minor=step(.5,abs(sector));
    float altitude=.307+.104*minor+.013*sin(t*.087+sector);
    float facing=length(ray.xz)*cos(local);
    vec2 p=vec2(length(ray.xz)*sin(local),ray.y*cos(altitude)-facing*sin(altitude));
    float z=facing*cos(altitude)+ray.y*sin(altitude);
    p*=vec2(1.15,1.)/(max(.35,z)*mix(.153,.116,minor));
    float r=length(p);
    float px=max(length(dFdy(p)),length(dFdx(p)));
    if(z>.5 && r<3.6) {
        float a=atan(p.y,p.x);
        float neutral=max(0.,1.-dot(Aspect,vec4(1.)));
        float ring=neutral+Aspect.x+Aspect.w;
        vec3 body=vec3(0.);
        if(ring>.001) {
            vec3 hue=mix(vec3(.42,.32,1.),vec3(1.,.428,.079),Aspect.x/max(.001,ring));
            hue=mix(hue,vec3(.88,.297,.96),Aspect.w/max(.001,ring));
            hue=mix(hue,StormTint.rgb,StormTint.w*.97);
            body+=ring*eclipse(sky,p,r,a,t,px,hue,Aspect.x);
        }
        if(Aspect.y>.001) body+=Aspect.y*moon(sky,p,r,a,t,px);
        if(Aspect.z>.001) body+=Aspect.z*crown(sky,p,r,a,t,px);
        if(Aspect.w>.001) {
            float crescent=thread(length(p+vec2(.075,.06))-.945,.041);
            body+=Aspect.w*(AQUA*crescent*smoothstep(.74,1.1,r)+MILK*glint(p*1.32));
        }
        vec3 lines=constellation(p+vec2(-.47,-.19),t,px);
        body+=lines*(.23+.97*Aspect.z+.54*Aspect.w)*smoothstep(.93-Aspect.z,1.1,r);
        sky=mix(sky,body,(1.-smoothstep(2.7,3.6,r))*smoothstep(-.02,.135,ray.y));
    }
    // A sub-LSB dither keeps the deep violet gradients smooth on 8-bit colour buffers.
    sky+=(hash21(gl_FragCoord.xy)-.5)/255.;
    fragColor=vec4(sky,ClockFade.y);
}
