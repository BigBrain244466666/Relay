in vec2 uv;
out vec4 result;
uniform vec2 uContour[192];
uniform vec2 uSize;
uniform vec3 uRGB;
uniform vec3 uLevels; // bass, pulse, high
vec3 palette(float shift){
 vec3 rgb=uRGB/255.;float mx=max(rgb.r,max(rgb.g,rgb.b)),mn=min(rgb.r,min(rgb.g,rgb.b)),d=mx-mn;
 float h=0.;if(d>0.){if(mx==rgb.r)h=mod((rgb.g-rgb.b)/d,6.);else if(mx==rgb.g)h=(rgb.b-rgb.r)/d+2.;else h=(rgb.r-rgb.g)/d+4.;}
 h=mod(h*60.+shift+720.,360.)/360.;
 float s=clamp(d*.95+.5,.55,.9),l=.55+mx*.15;
 vec3 k=mod(vec3(0.,8.,4.)+h*12.,12.);
 return l-s*min(l,1.-l)*max(vec3(-1.),min(min(k-3.,9.-k),vec3(1.)));
}
vec2 sampleContour(int i){return uContour[(i+192)%192];}
void main(){
 float logical=max(1.,min(uSize.x,uSize.y)*.5);
 vec2 p=(vec2(uv.x,1.-uv.y)*uSize-uSize*.5)/logical;
 float r=length(p),rad=r*2.;
 float bass=clamp(uLevels.x,0.,1.),pulse=clamp(uLevels.y,0.,1.);
 float baseA=rad<.35?mix(1.,.4,rad/.35):.4*clamp((1.-rad)/.65,0.,1.);
 vec3 col=mix(vec3(.025,.025,.035),palette(0.),baseA*(.12+bass*.29));
 float ang=atan(p.x,-p.y),index=mod(ang*30.5577490736+192.,192.);
 int i=int(floor(index+.5));float t=index-float(i)+.5;
 vec2 a=sampleContour(i-1),b=sampleContour(i),d=sampleContour(i+1);
 vec2 v=mix(mix((a+b)*.5,b,t),mix(b,(b+d)*.5,t),t);
 float aa=max(.65/logical,fwidth(r-v.x)*.5);
 float core=.0068*(1.8+.55*bass)*(1.+.30*pulse);
 float outer=(.235+.045*bass)*(1.+.25*pulse);
 float dist=abs(r-v.x),innerHalf=max(.0001,core*v.y*.5),outerHalf=max(innerHalf+.0001,outer*v.y*.5);
 // Analytic continuous equivalent of the original cumulative 12-layer opacity curve.
 float u=1.-clamp((dist-innerHalf)/(outerHalf-innerHalf),0.,1.);
 float glowAlpha=(.31+.13*bass)*(1.+.60*pulse)*pow(u,3.4);
 col=mix(col,palette(12.-8.4*u),clamp(glowAlpha,0.,1.));
 float inner=max(.08,v.x-innerHalf),outside=max(.08,v.x+innerHalf);
 float cover=smoothstep(inner-aa,inner+aa,r)*(1.-smoothstep(outside-aa,outside+aa,r));
 float g=clamp((p.x+p.y+.8)/1.6,0.,1.);
 vec3 coreCol=g<.48?mix(palette(-32.),palette(0.),g/.48):mix(palette(0.),palette(44.),(g-.48)/.52);
 col=mix(col,coreCol,cover*(.72+.22*pulse)*.86);
 result=vec4(col,1.);
}
