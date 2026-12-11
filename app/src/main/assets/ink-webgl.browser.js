"use strict";var InkWebGL=(()=>{var pg=Object.create;var cc=Object.defineProperty;var hg=Object.getOwnPropertyDescriptor;var mg=Object.getOwnPropertyNames;var vg=Object.getPrototypeOf,bg=Object.prototype.hasOwnProperty;var gg=(e,t,r)=>()=>{if(r)throw r[0];try{return e&&(t=e(e=0)),t}catch(a){throw r=[a],a}};var xr=(e,t)=>()=>{try{return t||e((t={exports:{}}).exports,t),t.exports}catch(r){throw t=0,r}},Np=(e,t)=>{for(var r in t)cc(e,r,{get:t[r],enumerable:!0})},Gp=(e,t,r,a)=>{if(t&&typeof t=="object"||typeof t=="function")for(let i of mg(t))!bg.call(e,i)&&i!==r&&cc(e,i,{get:()=>t[i],enumerable:!(a=hg(t,i))||a.enumerable});return e};var yr=(e,t,r)=>(r=e!=null?pg(vg(e)):{},Gp(t||!e||!e.__esModule?cc(r,"default",{value:e,enumerable:!0}):r,e)),xg=e=>Gp(cc({},"__esModule",{value:!0}),e);var qp=xr((i1,mu)=>{"use strict";var Up=(()=>{let e=152587890625e-16,t=4.5,r=(c,d)=>c[0]*d[0]+c[1]*d[1]+c[2]*d[2];function a(c){if(c==null||c===!1)return null;if(typeof c!="object"||Array.isArray(c)||Object.keys(c).some(v=>!["footprint","projection","variance"].includes(v)))throw new TypeError("Expected Gaussian footprint and projection settings");let{footprint:d="legacy",projection:u="affine",variance:m=.3}=c;if(!["legacy","compensated"].includes(d)||!["affine","ray"].includes(u)||!Number.isFinite(m)||m<0||m>4)throw new RangeError("Gaussian filter needs legacy or compensated footprint, affine or ray projection, and variance in [0,4]");let g=d==="compensated",p=u==="ray";return g||p?{footprint:d,projection:u,variance:m,compensated:g,ray:p}:null}function i(c,d,u,m){let g=Math.max(0,c*u-d*d),p=m*(Math.max(0,c+u)+m);return p>0?Math.sqrt(g/(g+p)):1}function n(c,d){let[u,m,g,p,v,x]=c,b=[d[0],d[4],d[8]],y=[d[1],d[5],d[9]],_=[-d[2],-d[6],-d[10]],A=([R,h,E])=>[u*R+m*h+g*E,m*R+p*h+v*E,g*R+v*h+x*E],w=A(b),k=A(y),T=A(_);return[r(b,w),r(y,w),r(_,w),r(y,k),r(_,k),r(_,T)]}function s([c,d,u,m,g,p]){let v=Math.max(c,m,p,1e-30)*1e-7,x=Math.sqrt(Math.max(c,v)),b=d/x,y=u/x,_=Math.sqrt(Math.max(m-b*b,v)),A=(g-b*y)/_,w=Math.sqrt(Math.max(p-y*y-A*A,v));return{factor:[1/x,-b/(x*_),1/_,(b*A-y*_)/(x*_*w),-A/(_*w),1/w],covariance:[x*x,x*b,x*y,b*b+_*_,b*y+_*A,y*y+A*A+w*w]}}function o(c,d,u,m,g,p){let v=2*t,x=d*d-v*g,b=c*d-v*m,y=v*(d*d*u-2*d*c*m+c*c*g-v*(u*g-m*m)),_=Math.sqrt(Math.max(0,y));return[(b-_)*p/x,(b+_)*p/x]}function l(c,d,u,m,g,p){let v=c[2],x=p*(v/u)**2,b=d.slice();b[0]+=x,b[3]+=x;let{factor:y,covariance:_}=s(b),[A,w,k]=c,T=y[0]*A,R=y[1]*A+y[2]*w,h=y[3]*A+y[4]*w+y[5]*k,F=v-3*Math.sqrt(_[5])<=m?null:[...o(A,v,_[0],_[2],_[5],u),...o(w,v,_[3],_[4],_[5],u)];function B(z,M){let S=z/u,I=M/u,D=y[0]*S,L=y[1]*S+y[2]*I,P=y[3]*S+y[4]*I+y[5],j=Math.min(g,Math.max(m,(D*T+L*R+P*h)/(D*D+L*L+P*P))),U=T-D*j,O=R-L*j,q=h-P*j;return-.5*(U*U+O*O+q*q)}return{bounds:F,power:B}}return Object.freeze({prepare:a,opacity:i,cameraCovariance:n,perspective:l,minimum:e,cutoff:t,glsl:`
float gaussianOpacity(vec3 cov, float v) {
  float base = max(0.0, cov.x*cov.z - cov.y*cov.y);
  float change = v*(max(0.0,cov.x+cov.z)+v);
  return change > 0.0 ? sqrt(base/(base+change)) : 1.0;
}
vec2 gaussianLimits(float x, float z, float variance, float crossTerm, float zz, float focal) {
  float a = z*z - 9.0*zz, b = x*z - 9.0*crossTerm;
  float halfWidth = sqrt(max(0.0,9.0*(z*z*variance-2.0*z*x*crossTerm+x*x*zz-9.0*(variance*zz-crossTerm*crossTerm))));
  return (b+vec2(-halfWidth,halfWidth))*focal/a;
}
mat3 gaussianFactor(inout mat3 cov) {
  float eps = max(max(cov[0][0],cov[1][1]),max(cov[2][2],1e-30))*1e-7;
  float a = sqrt(max(cov[0][0],eps)), b = cov[0][1]/a, c = cov[0][2]/a;
  float d = sqrt(max(cov[1][1]-b*b,eps)), e = (cov[1][2]-b*c)/d;
  float f = sqrt(max(cov[2][2]-c*c-e*e,eps));
  mat3 L = mat3(a,b,c,0,d,e,0,0,f);
  cov = L*transpose(L);
  return mat3(1.0/a,-b/(a*d),(b*e-c*d)/(a*d*f),0,1.0/d,-e/(d*f),0,0,1.0/f);
}
`})})();typeof mu<"u"?mu.exports=Up:globalThis[Symbol.for("ink-studio.gaussian-filter")]=Up});var $p=xr((s1,lc)=>{"use strict";var Vp=(()=>{let e=["reset","accepted","unowned","outside","owner","depth"],t={weight:[0,.95,.55],depthPixels:[.05,4,.75],maxGap:[.001,10,.2]};function r(o){if(o===void 0||o===!1)return null;let l=o===!0?{}:o;if(!l||Object.getPrototypeOf(l)!==Object.prototype||Object.keys(l).some(c=>!Object.hasOwn(t,c)))throw new TypeError("Surface history expects a boolean or weight, depthPixels and maxGap");let f={};for(let[c,[d,u,m]]of Object.entries(t)){let g=Object.hasOwn(l,c)?l[c]:m;if(!Number.isFinite(g)||g<d||g>u)throw new RangeError("Invalid surface history "+c);f[c]=g}return f.weight>0?{...f,key:JSON.stringify(f)}:null}function a(o,l,f,c){return c?"cut":o?o.source!==l.source||o.layout!==l.layout?"source":o.w!==l.w||o.h!==l.h?"resize":o.camera.ortho!==l.camera.ortho?"projection":l.time<o.time||l.time-o.time>f.maxGap?"time":o.key!==f.key?"settings":null:"first"}function i(o,l,f,c){let d=Object.fromEntries(e.map(u=>[u,0]));for(let u of o)d[e[u]]++;return{w:l,h:f,reset:c,counts:d,mask:o}}function n(o,l,f,c,d,u,m,g){let p=o.view,v=l.view,x=2*o.tangent*(o.ortho?1:m)/c,b=(d+.5-f*.5)*x-p[12],y=(c*.5-u-.5)*x-p[13],_=-m-p[14],A=p[0]*b+p[1]*y+p[2]*_,w=p[4]*b+p[5]*y+p[6]*_,k=p[8]*b+p[9]*y+p[10]*_,T=v[0]*A+v[4]*w+v[8]*k+v[12],R=v[1]*A+v[5]*w+v[9]*k+v[13],h=-(v[2]*A+v[6]*w+v[10]*k+v[14]),E=2*l.tangent*(l.ortho?1:h)/c;return g[0]=Math.floor(f*.5+T/E),g[1]=Math.floor(c*.5-R/E),g[2]=h,g[3]=E,h>=l.clipNear&&h<=l.clipFar&&g[0]>=0&&g[0]<f&&g[1]>=0&&g[1]<c}function s(){let o;return Object.freeze({clear(){o=void 0},resolve(l,f,{cut:c=!1,capture:d=!1}={}){let{w:u,h:m,camera:g,color:p,alpha:v,depth:x,owners:b,keys:y}=l,_=a(o,l,f,c),A=d&&new Uint8Array(u*m);if(!_){let w=o,k=[0,0,0,0];for(let T=0;T<m;T++)for(let R=0;R<u;R++){let h=T*u+R,E;if(!b[h]||!Number.isFinite(x[h]))E=2;else if(!n(g,w.camera,u,m,R,T,x[h],k))E=3;else{let F=k[1]*u+k[0];if(!w.owners[F]||y[b[h]]!==w.keys[w.owners[F]])E=4;else if(!Number.isFinite(w.depth[F])||Math.abs(w.depth[F]-k[2])>Math.max(1e-4,f.depthPixels*k[3]))E=5;else{E=1;let B=((m-1-T)*u+R)*3,z=((m-1-k[1])*u+k[0])*3,M=v?v[h]/255:1,S=w.alpha?w.alpha[F]/255:1,I=f.weight,D=(1-I)*M+I*S;for(let L=0;L<3;L++)p[B+L]=D>1e-6?(p[B+L]*M*(1-I)+w.color[z+L]*S*I)/D:0;v&&(v[h]=Math.round(D*255))}}A&&(A[h]=E)}}return o={...l,key:f.key,color:p.slice(),alpha:v?.slice(),depth:x.slice(),owners:b.slice(),keys:y.slice()},A?i(A,u,m,_):void 0}})}return Object.freeze({prepare:r,resets:a,summary:i,history:s})})();typeof lc<"u"&&lc.exports?lc.exports=Vp:globalThis[Symbol.for("ink-studio.surface-history")]=Vp});var Jp=xr((d1,uc)=>{"use strict";var Yp=(()=>{let e=i=>i&&Object.getPrototypeOf(i)===Object.prototype;function t(i){if(!Number.isFinite(i)||i<0||i>1)throw new RangeError("Coverage filter sharpness must be between 0 and 1");return 1-i}function r(i){if(i===void 0||i===!1)return null;let n=i===!0?{}:i;if(!e(n)||Object.keys(n).some(c=>c!=="sharpness"&&c!=="materials"))throw new TypeError("Coverage filter needs a boolean or an object with sharpness and materials");let{sharpness:s=0,materials:o={}}=n;if(!e(o)||Object.keys(o).length>256)throw new TypeError("Coverage filter needs a map of up to 256 material names");let l=new Map(Object.entries(o).map(([c,d])=>{if(!c.trim())throw new TypeError("Coverage filter material names must be nonempty");return[c,t(d)]})),f=t(s);return!f&&![...l.values()].some(Boolean)?null:{fallback:f,varied:l.size>0||f!==1,at:c=>c==null?f:l.get(String(c))??f}}function a(i,n,s,o,l,f){let{color:c,alpha:d,w:u,matte:m}=s;for(let g=0;g<l;g++)for(let p=0;p<o;p++){let v=g*o+p,x=(l-1-g)*o+p,b=g*2*u+p*2,y=(l*2-1-g*2)*u+p*2,_=f?.[v]??1;if(!_)continue;let A=n?n[x]/255:1,w=i[v*3]*A,k=i[v*3+1]*A,T=i[v*3+2]*A,R=A,h=0;for(let B=0;B<4;B++){let z=B&1,M=B>>1,S=b+z+M*u,I=y+z-M*u,D=Math.min(_,m?.[S]??1)*.25,L=d?d[I]/255:1,P=D*L/255;w+=c[S*3]*P,k+=c[S*3+1]*P,T+=c[S*3+2]*P,R+=D*(L-A),h+=D}let E=A*h,F=R>1e-6?1/R:0;i[v*3]=(w-i[v*3]*E)*F,i[v*3+1]=(k-i[v*3+1]*E)*F,i[v*3+2]=(T-i[v*3+2]*E)*F,n&&(n[x]=Math.round(Math.min(1,Math.max(0,R))*255))}}return Object.freeze({prepare:r,filter:a})})();typeof uc<"u"&&uc.exports?uc.exports=Yp:globalThis[Symbol.for("ink-studio.coverage-filter")]=Yp});var hh=xr((x1,gu)=>{"use strict";var ph=(()=>{let e=Uint8Array.of(137,80,78,71,13,10,26,10),t=new Uint32Array(256);for(let o=0;o<256;o++){let l=o;for(let f=0;f<8;f++)l=l&1?3988292384^l>>>1:l>>>1;t[o]=l>>>0}function r(o){let l=4294967295;for(let f of o)l=t[(l^f)&255]^l>>>8;return(l^4294967295)>>>0}function a(o,l){let f=new Uint8Array(l.length+12),c=new DataView(f.buffer);c.setUint32(0,l.length);for(let d=0;d<4;d++)f[4+d]=o.charCodeAt(d);return f.set(l,8),c.setUint32(f.length-4,r(f.subarray(4,-4))),f}function i(o,l,f,c=1){let d=o*c;if(f.length!==d*l)throw new Error("PNG pixel count does not match its shape");let u=new Uint8Array((d+1)*l);for(let m=0;m<l;m++)u.set(f.subarray(m*d,(m+1)*d),m*(d+1)+1);return u}function n(o,l,f,c,d,u){let m=new Uint8Array(13),g=new DataView(m.buffer);g.setUint32(0,o),g.setUint32(4,l),m[8]=8,m[9]=3;let p=[e,a("IHDR",m),a("PLTE",f)];return c&&p.push(a("tRNS",c)),u&&p.push(a("inKD",u)),p.push(a("IDAT",d),a("IEND",new Uint8Array(0))),p}function s(o,l,f,c){let d=new Uint8Array(13),u=new DataView(d.buffer);return u.setUint32(0,o),u.setUint32(4,l),d[8]=8,d[9]=6,[e,a("IHDR",d),...c?[a("inKD",c)]:[],a("IDAT",f),a("IEND",new Uint8Array(0))]}return Object.freeze({crc32:r,chunk:a,scanlines:i,indexed:n,rgba:s})})();typeof gu<"u"?gu.exports=ph:globalThis[Symbol.for("ink-studio.png-bytes")]=ph});var vh=xr((y1,xu)=>{"use strict";var mh=(()=>{let e=38*Math.PI/180,t=24,r=Number.isFinite,a=(h,E)=>{if(!h)throw new RangeError("Camera lens: "+E)},i=h=>r(h)&&h>0&&h<Math.PI;function n(h,E=t){a(r(h)&&h>0&&r(E)&&E>0,"focal length and sensor height must be positive millimeters");let F=2*Math.atan(E/2/h);return a(i(F),"lens must have a representable vertical field of view"),F}function s(h,E=t){a(i(h)&&r(E)&&E>0,"invalid field of view or sensor height");let F=E/2/Math.tan(h/2);return a(r(F)&&F>0,"lens must have a representable focal length"),F}function o(h={},E={}){let F=E.sensorHeight??h.sensorHeight??t;a(r(F)&&F>0,"sensor height must be positive millimeters"),E.fov!==void 0&&E.focalLength!==void 0&&a(Math.abs(E.fov-n(E.focalLength,F))<1e-10,"choose field of view or focal length");let B=h.fov??(h.focalLength!==void 0?n(h.focalLength,h.sensorHeight):e),z=E.fov??B;E.focalLength!==void 0?z=n(E.focalLength,F):E.sensorHeight!==void 0&&E.fov===void 0&&(z=n(s(B,h.sensorHeight),F)),a(i(z),"vertical field of view must be in (0, pi)");let M=E.focusDistance??h.focusDistance;return a(M===void 0||r(M)&&M>0,"focus distance must be positive"),{fov:z,sensorHeight:F,focalLength:s(z,F),...M!==void 0&&{focusDistance:M}}}function l(h={},...E){let F={target:[0,0,0],dist:12,yaw:0,pitch:0,...h,...o(h)};for(let B of E)if(B){let z=o(F,B);F={...F,...B,...z},B.projection!==void 0&&B.ortho===void 0&&(F.ortho=B.projection==="orthographic")}return F.ortho===void 0&&(F.ortho=F.projection==="orthographic"),a(Array.isArray(F.target)&&F.target.length===3&&F.target.every(r)&&[F.yaw,F.pitch,F.dist].every(r)&&F.dist>0,"finite target, orbit and positive distance required"),F.target=F.target.slice(),F.composition!==void 0&&(F.composition=f(F.composition).slice()),F}function f(h){return a(Array.isArray(h)&&h.length===2&&h.every(E=>r(E)&&E>=0&&E<=1),"composition is a normalized screen point [u,v]"),h}function c(h,E){if(a(r(E)&&E>0,"aspect must be positive"),!h.composition)return h.target;let[F,B]=f(h.composition),z=h.dist*Math.tan(h.fov/2),M=Math.sin(h.yaw),S=Math.cos(h.yaw),I=Math.sin(h.pitch),D=Math.cos(h.pitch),L=[S,0,-M],P=[-I*M,D,-I*S],j=(.5-F)*2*z*E,U=(B-.5)*2*z;return h.target.map((O,q)=>O+L[q]*j+P[q]*U)}let d=(h,E)=>h[0]*E[0]+h[1]*E[1]+h[2]*E[2],u=(h,E)=>[h[1]*E[2]-h[2]*E[1],h[2]*E[0]-h[0]*E[2],h[0]*E[1]-h[1]*E[0]];function m(h){let E=B=>Array.isArray(B)&&B.length===3&&B.every(r);a(h&&[h.eye,h.right,h.up,h.back].every(E),"pose requires a finite eye and camera axes");let F=[h.right,h.up,h.back];return a(F.every(B=>Math.abs(d(B,B)-1)<1e-4)&&Math.abs(d(F[0],F[1]))<1e-4&&Math.abs(d(F[0],F[2]))<1e-4&&Math.abs(d(F[1],F[2]))<1e-4&&d(u(F[0],F[1]),F[2])>.9999,"pose axes must be right-handed and orthonormal"),Object.fromEntries(["eye","right","up","back"].map(B=>[B,h[B].slice()]))}function g(h){return a(h&&h.length===16&&Array.from(h).every(r),"view matrix must be finite"),m({eye:[-(h[0]*h[12]+h[1]*h[13]+h[2]*h[14]),-(h[4]*h[12]+h[5]*h[13]+h[6]*h[14]),-(h[8]*h[12]+h[9]*h[13]+h[10]*h[14])],right:[h[0],h[4],h[8]],up:[h[1],h[5],h[9]],back:[h[2],h[6],h[10]]})}function p(h){let{eye:E,right:F,up:B,back:z}=m(h);return[F[0],B[0],z[0],0,F[1],B[1],z[1],0,F[2],B[2],z[2],0,-d(F,E),-d(B,E),-d(z,E),1]}function v(h,E=0){a(r(E),"camera setback must be finite");let F=m(h);return F.eye=F.eye.map((B,z)=>B-F.back[z]*E),F}function x(h,E,{setback:F=0}={}){let B=v(h,F),z=E.translation??[0,0,0],M=E.rotation??[0,0,0];a([z,M].every(U=>Array.isArray(U)&&U.length===3&&U.every(r)),"camera motion requires finite world translation and rotation vectors");let S=Math.hypot(...M);a(r(S),"rotation magnitude must be finite");let I=S?M.map(U=>U/S):[0,0,1],D=Math.cos(S),L=Math.sin(S);function P(U){let O=u(I,U),q=d(I,U)*(1-D);return U.map((W,Y)=>W*D+O[Y]*L+I[Y]*q)}let j=P(B.back);return{eye:B.eye.map((U,O)=>U+z[O]+j[O]*F),right:P(B.right),up:P(B.up),back:j}}let b=(h,E,F)=>Math.max(E,Math.min(F,h));function y(h,E){if(!E)return h;let{yaw:F,pitch:B,dist:z}=h;if(E.yaw&&E.yaw[1]-E.yaw[0]<2*Math.PI){let M=(E.yaw[0]+E.yaw[1])/2,S=F-M,I=M+Math.atan2(Math.sin(S),Math.cos(S));F+=b(I,...E.yaw)-I}return E.pitch&&(B=b(B,...E.pitch)),E.distance&&(z=b(z,...E.distance)),{...h,yaw:F,pitch:B,dist:z}}function _(h,E,F,B){let z=Math.sin(h),M=Math.cos(h),S=Math.cos(E),I=S<0?-1:1,D=[S*z,Math.sin(E),S*M],L=[I*M,0,-I*z];return{eye:B.map((P,j)=>P+F*D[j]),right:L,up:u(D,L),back:D}}function A(h,E,F){let B=h.slice();for(let z=0;z<2;z++){let M=F[0]*h[z]+F[1]*h[4+z]+F[2]*h[8+z]+h[12+z];B[z+12]+=Math.round(M*E)/E-M}return B}function w(h,E,F,B,z=1){let M=D=>D===!0?{snap:!0}:D||{},{snap:S,anchor:I=[0,0,0]}={...M(F),...M(B)};return!h.ortho||!S||B===!1?h.view:(a(Array.isArray(I)&&I.length===3&&Array.from(I).every(r),"snap anchor must be finite XYZ"),A(h.view,E/(2*h.tangent*h.dist*z),I))}function k(h,E,F,B,{orbit:z,impulse:M,probe:S=!1}={}){a([F,B].every(ye=>r(ye)&&ye>0),"viewport must be positive");let I=E.cameraTime??(E.timeDomains??h.timeDomains)?.read("camera").sampleTime??E.time??E.t??h.lookSnapshot?.time,D=I??0,L=h.cameraRig?.sample(D,{shot:E.cameraShot}).camera,P=l(h.cam,L,S?void 0:E.camera),U=o(P,Object.fromEntries((S?["fov"]:["fov","focalLength","sensorHeight","focusDistance"]).filter(ye=>E[ye]!==void 0).map(ye=>[ye,E[ye]]))),O=E.lensScale??1,q=E.zoom??1;a(r(O)&&O>0&&r(q)&&q>0,"lens scale and zoom must be positive");let W=Math.tan(U.fov/2)/O,Y=F/B,K=E.ortho??(E.projection===void 0?P.ortho:E.projection==="orthographic"),ae=E.lockCamera?void 0:h.anim,te=E.dist??P.dist/q,pe=S?void 0:E.cameraOrbitOffset;pe!==void 0&&(a(Array.isArray(pe)&&pe.length===2&&Array.from(pe).every(r),"orbit offset needs two finite angles"),a(!P.pose||!pe.some(Boolean),"orbit offset requires an orbit-authored camera"));let oe=pe?.[0]??0,$=pe?.[1]??0,{yaw:ne,pitch:G,dist:J}=y({yaw:(E.yaw??P.yaw)+oe,pitch:(E.pitch??P.pitch)+$,dist:te/(ae?.zoom||1)},z);a([ne,G,J].every(r)&&J>0,"finite orbit and positive distance required");let re=!(E.target&&Object.hasOwn(E.target,"framebuffer"))&&E.target!=null?E.target:P.target;a((Array.isArray(re)||ArrayBuffer.isView(re))&&re.length===3&&Array.from(re).every(r),"target must be finite XYZ");let Z=c({target:Array.from(re),yaw:ne,pitch:G,dist:J,fov:2*Math.atan(W),composition:E.composition??P.composition},Y).map((ye,Te)=>ye+(ae?.kick?.[Te]??0)),H=h.radius??14,Q=K&&!L&&!P.pose?2*H+4:0,Se=J+Q,ge=P.pose??_(ne,G,Se,Z),xe=!S&&M?.(h,{...E,cameraTime:I},v(ge,Q));return xe&&(xe.translation.some(Boolean)||xe.rotation.some(Boolean))&&(ge=x(ge,xe,{setback:Q})),{base:P,lens:U,time:D,motion:xe||null,pose:ge,view:p(ge),framed:Z,yaw:ne,pitch:G,dist:J,dist0:te,distance:Se,radius:H,setback:Q,aspect:Y,tangent:W,ortho:K,clipNear:Math.max(.4,.15*J),clipFar:400}}function T({view:h,focal:E,ortho:F,width:B,height:z}){let M=([I,D,L])=>[h[0]*I+h[4]*D+h[8]*L+h[12],h[1]*I+h[5]*D+h[9]*L+h[13],-(h[2]*I+h[6]*D+h[10]*L+h[14])];function S([I,D,L]){let P=E/(F?1:L);return[B*.5+I*P,z*.5-D*P]}return{viewPoint:M,project:S}}function R(h,E,F,B,z,M){let S=E.slice(),I=[0,0,0],D={origin:S,direction:I,axial:1};return(L,P)=>{let j=(L-F/2)/z,U=(P-B/2)/z;D.axial=M?1:1/Math.hypot(j,U,1);for(let O=0;O<3;O++){let q=O*4,W=j*h[q]+U*h[q+1];S[O]=E[O]+(M?W:0),I[O]=M?-h[q+2]:(W-h[q+2])*D.axial}return D}}return Object.freeze({rays:R,rasterProjector:T,defaultFov:e,defaultSensorHeight:t,fieldOfView:n,focalLength:s,resolve:o,view:l,composition:f,target:c,pose:m,fromView:g,matrix:p,listenerPose:v,applyMotion:x,constrain:y,orbitPose:_,frame:k,snapView:A,artView:w})})();typeof xu<"u"?xu.exports=mh:globalThis[Symbol.for("ink-studio.camera-lens")]=mh});var xh=xr((w1,yu)=>{"use strict";var gh=(()=>{let e=Number.isFinite,t=2*Math.PI,r=()=>[0,0,0],a={eye:[0,0,0],right:[1,0,0],up:[0,1,0],back:[0,0,1]},i=(D,L)=>{if(!D)throw new TypeError("Camera impulses: "+L)},n=D=>D&&typeof D=="object"&&!Array.isArray(D)&&[Object.prototype,null].includes(Object.getPrototypeOf(D)),s=(D,L)=>n(D)&&Object.keys(D).every(P=>L.includes(P)),o=D=>typeof D=="string"&&/^[A-Za-z0-9_][A-Za-z0-9_.:-]{0,95}$/.test(D)&&!["__proto__","prototype","constructor"].includes(D),l=D=>Array.isArray(D)&&D.length===3&&D.every(L=>e(L)&&Math.abs(L)<=1e6),f=(D,L,P)=>e(D)&&D>=L&&D<=P,c=D=>Math.hypot(...D),d=(D,L)=>D.map(P=>P*L),u=(D,L)=>D.reduce((P,j,U)=>P+j*L[U],0),m=(D,L)=>[D[1]*L[2]-D[2]*L[1],D[2]*L[0]-D[0]*L[2],D[0]*L[1]-D[1]*L[0]],g=(D,L)=>D.map((P,j)=>P-L[j]),p=(D,L=[0,0,1])=>c(D)>1e-10?d(D,1/c(D)):L.slice(),v=D=>(D=Math.max(0,Math.min(1,D)),D*D*(3-2*D)),x=D=>(D&&typeof D=="object"&&(Object.values(D).forEach(x),Object.freeze(D)),D);function b(D,L=0){return i(L<=32,"data nesting budget exceeded"),Array.isArray(D)?D.map(P=>b(P,L+1)):n(D)?Object.fromEntries(Object.entries(D).filter(([,P])=>P!==void 0).map(([P,j])=>[P,b(j,L+1)])):(i(D===null||typeof D=="string"||typeof D=="boolean"||e(D),"expected finite JSON data"),D)}function y(D,L){let P=D>>>0;for(let j of String(L))P=Math.imul(P^j.charCodeAt(0),16777619)>>>0;return P}function _(D,L){let P=(Math.imul(D|0,374761393)^L)>>>0;return P=Math.imul(P^P>>>13,1274126177),((P^P>>>16)>>>0)/4294967295*2-1}function A(D,L){let P=Math.floor(D),j=v(D-P);return _(P,L)*(1-j)+_(P+1,L)*j}function w(D=a){i(n(D)&&[D.eye,D.right,D.up,D.back].every(l),"expected an unshaken eye and orthonormal camera basis");let L=[D.right,D.up,D.back];return i(L.every(P=>Math.abs(c(P)-1)<1e-4)&&Math.abs(u(L[0],L[1]))<1e-4&&Math.abs(u(L[0],L[2]))<1e-4&&Math.abs(u(L[1],L[2]))<1e-4&&u(m(L[0],L[1]),L[2])>.9999,"camera basis must be right-handed and orthonormal"),D}function k(D,L){return[0,1,2].map(P=>D[0]*L.right[P]+D[1]*L.up[P]+D[2]*L.back[P])}function T(D){if(D===void 0||D===!1)return null;i(s(D,["inner","outer","power"]),"invalid distance falloff");let{inner:L=0,outer:P=20,power:j=2}=D;return i(f(L,0,1e6)&&f(P,0,1e6)&&P>L&&f(j,.05,16),"falloff needs increasing radii and a positive power"),{inner:L,outer:P,power:j}}function R(D,L,P,j){i(s(D,["id","time","duration","translation","rotation","space","direction","source","falloff","propagationSpeed","frequency","damping","attack","release","profile","weight","seed","lever","angularGain","enabled"]),"unknown impulse field");let{id:U=L,time:O=P,duration:q=.7,translation:W=[0,0,0],rotation:Y=[0,0,0],space:K="camera",direction:ae,source:te,propagationSpeed:pe=0,frequency:oe=12,damping:$=7,attack:ne=.015,release:G=q*.2,profile:J="spring",weight:X=1,seed:re=j,lever:V,angularGain:Z=0,enabled:H=!0}=D;i(o(U)&&f(O,0,1e12)&&f(q,1e-4,3600)&&l(W)&&l(Y)&&["camera","world","impact"].includes(K)&&["spring","shake","pulse"].includes(J)&&f(oe,.01,240)&&f($,0,1e3)&&f(ne,0,q)&&f(G,1e-6,q)&&f(X,0,16)&&Number.isSafeInteger(re)&&f(re,0,4294967295)&&typeof H=="boolean","invalid impulse settings"),i((ae===void 0||l(ae)&&c(ae)>1e-8)&&(te===void 0||l(te))&&(K!=="impact"||te!==void 0||ae!==void 0)&&(ae===void 0||K==="impact"),"impact space needs a source or nonzero world direction"),i(f(pe,0,1e6)&&(!pe||te!==void 0)&&(V===void 0||l(V))&&f(Z,0,100),"invalid propagation or angular leverage");let Q=T(D.falloff);return i(!Q||te!==void 0,"distance falloff needs a source"),{id:U,time:O,duration:q,translation:W.slice(),rotation:Y.slice(),space:K,direction:ae?p(ae):null,source:te?.slice()??null,falloff:Q,propagationSpeed:pe,frequency:oe,damping:$,attack:ne,release:G,profile:J,weight:X,seed:re,lever:V?.slice()??null,angularGain:Z,enabled:H}}function h(D,L){i(s(D,["id","translation","rotation","space","frequency","octaves","persistence","weight","seed","time","fadeIn","enabled"]),"unknown handheld field");let{id:P,translation:j=[.006,.009,.002],rotation:U=[.001,.0012,8e-4],space:O="camera",frequency:q=.65,octaves:W=3,persistence:Y=.45,weight:K=1,seed:ae=L,time:te=0,fadeIn:pe=.5,enabled:oe=!0}=D;return i(o(P)&&l(j)&&l(U)&&["camera","world"].includes(O)&&f(q,.01,120)&&Number.isSafeInteger(W)&&f(W,1,5)&&f(Y,0,1)&&f(K,0,16)&&Number.isSafeInteger(ae)&&f(ae,0,4294967295)&&f(te,0,1e12)&&f(pe,0,60)&&typeof oe=="boolean","invalid handheld layer"),{id:P,translation:j.slice(),rotation:U.slice(),space:O,frequency:q,octaves:W,persistence:Y,weight:K,seed:ae,time:te,fadeIn:pe,enabled:oe}}function E(D){let L=b(D);for(let P of["direction","source","falloff","lever"])L[P]===null&&delete L[P];return L}function F(D={}){i(s(D,["impulses","handheld","seed","translationLimit","rotationLimit","maxImpulses"]),"unknown configuration field");let{impulses:L=[],handheld:P=[],seed:j=1,translationLimit:U=1,rotationLimit:O=.35,maxImpulses:q=256}=D;i(Number.isSafeInteger(j)&&f(j,0,4294967295)&&f(U,0,100)&&f(O,0,Math.PI)&&Number.isSafeInteger(q)&&f(q,1,2048)&&Array.isArray(L)&&L.length<=q&&Array.isArray(P)&&P.length<=32,"invalid limits, seed or history budget");let W=L.map((Z,H)=>R(Z,"impulse."+(H+1),0,y(j,Z.id??"impulse."+(H+1)))),Y=P.map(Z=>h(Z,y(j,Z.id))),K=0,ae=0,te=L.length;i(new Set(W.map(Z=>Z.id)).size===W.length&&new Set(Y.map(Z=>Z.id)).size===Y.length,"duplicate impulse or handheld ID");let pe=null,oe=null,$=Z=>Z.slice().sort((H,Q)=>H.time-Q.time||(H.id<Q.id?-1:H.id>Q.id?1:0));function ne(Z=K,{pose:H=a}={}){i(f(Z,0,1e12),"sample time must be nonnegative and finite"),w(H);let Q=r(),Se=r(),ge=[],xe=[];function ye(de,Ue,Ce,ke,_e){for(let me=0;me<3;me++)Q[me]+=Ce[me],Se[me]+=ke[me];ge.push({id:de,type:Ue,..._e,translation:Ce,rotation:ke})}for(let de of pe??(pe=$(W))){if(!de.enabled)continue;let Ue=de.source?c(g(H.eye,de.source)):0,Ce=de.propagationSpeed?Ue/de.propagationSpeed:0,ke=Z-de.time-Ce,_e=de.weight*(de.falloff?Math.pow(Math.max(0,Math.min(1,(de.falloff.outer-Ue)/(de.falloff.outer-de.falloff.inner))),de.falloff.power):1);if(!_e||ke>=de.duration)continue;if(ke<0){xe.push({id:de.id,arrival:de.time+Ce,delay:Ce,distance:Ue,gain:_e});continue}let me=1-v((ke-(de.duration-de.release))/de.release),Ne=de.attack?v(ke/de.attack):1,st=me*Math.exp(-ke*de.damping),tt=de.profile==="spring"?Math.sin(t*de.frequency*ke)*st*Ne:de.profile==="pulse"?Ne*(1-ke/de.duration)**2*me:Ne*st,Ve=H;if(de.space==="world"&&(Ve=a),de.space==="impact"){let ie=de.direction??p(g(H.eye,de.source),H.back),Pe=Math.abs(ie[1])>.97?[1,0,0]:[0,1,0],ue=p(m(Pe,ie));Ve={right:ue,up:m(ie,ue),back:ie}}let Ke=(ie,Pe,ue)=>ie*tt*_e*(de.profile==="shake"?A(ke*de.frequency*(1+Pe*.13),de.seed+ue+Pe*231):1),Xe=k(de.translation.map((ie,Pe)=>Ke(ie,Pe,11)),Ve),ut=k(de.rotation.map((ie,Pe)=>Ke(ie,Pe,397)),Ve);if(de.lever&&de.angularGain){let ie=d(m(k(de.lever,H),Xe),de.angularGain);for(let Pe=0;Pe<3;Pe++)ut[Pe]+=ie[Pe]}ye(de.id,"impulse",Xe,ut,{age:ke,arrival:de.time+Ce,delay:Ce,distance:Ue,gain:_e,envelope:tt,profile:de.profile,space:de.space})}for(let de of oe??(oe=$(Y))){let _e=function(me,Ne){let st=0,tt=0,Ve=1;for(let Ke=0;Ke<de.octaves;Ke++)st+=A(Ue*de.frequency*(1+me*.17)*2**Ke,de.seed+Ne+me*307+Ke*647)*Ve,tt+=Ve,Ve*=de.persistence;return st/tt*Ce};var je=_e;if(!de.enabled||Z<de.time)continue;let Ue=Z-de.time,Ce=de.weight*(de.fadeIn?v(Ue/de.fadeIn):1),ke=de.space==="camera"?H:a;Ce&&ye(de.id,"handheld",k(de.translation.map((me,Ne)=>me*_e(Ne,0)),ke),k(de.rotation.map((me,Ne)=>me*_e(Ne,991)),ke),{age:Ue,gain:Ce,frequency:de.frequency,space:de.space})}let Te=c(Q),Fe=c(Se),Re=Te?Math.min(1,U/Te):1,Oe=Fe?Math.min(1,O/Fe):1;return x({time:Z,translation:d(Q,Re),rotation:d(Se,Oe),contributions:ge,pending:xe,limits:{translationScale:Re,rotationScale:Oe},activeCount:ge.length})}function G(Z){i(W.length<q,"impulse history budget reached; cancel, prune or clear history");let H=te+1;for(i(Number.isSafeInteger(H),"serial budget exceeded");W.some(Se=>Se.id==="impulse."+H);)H++,i(Number.isSafeInteger(H),"serial budget exceeded");let Q=R(Z,"impulse."+H,K,y(j,Z?.id??"impulse."+H));return i(!W.some(Se=>Se.id===Q.id),"duplicate impulse ID"),W.push(Q),pe=null,te=H,Q.id}function J(){return{format:"ink-studio/camera-impulses",version:1,time:K,compensation:ae,serial:te,settings:{seed:j,translationLimit:U,rotationLimit:O,maxImpulses:q},impulses:W.map(E),handheld:b(Y)}}let X=J();function re(Z){i(n(Z)&&Z.format==="ink-studio/camera-impulses"&&Z.version===1&&f(Z.time,0,1e12)&&e(Z.compensation??0)&&Math.abs(Z.compensation??0)<=Number.EPSILON*Math.max(1,Z.time)*4&&Array.isArray(Z.impulses)&&Array.isArray(Z.handheld)&&Number.isSafeInteger(Z.serial)&&Z.serial>=0&&s(Z.settings,["seed","translationLimit","rotationLimit","maxImpulses"])&&Object.entries({seed:j,translationLimit:U,rotationLimit:O,maxImpulses:q}).every(([Q,Se])=>Z.settings[Q]===Se),"incompatible checkpoint");let H=F({...Z.settings,impulses:Z.impulses,handheld:Z.handheld}).snapshot();return W=H.impulses.map((Q,Se)=>R(Q,Q.id,0,j+Se*101>>>0)),Y=H.handheld.map((Q,Se)=>h(Q,j+Se*139>>>0)),pe=oe=null,K=Z.time,ae=Z.compensation??0,te=Z.serial,V}let V=Object.freeze({sample:ne,emit:G,impulse:G,get time(){return K},advance(Z,H){i(f(Z,0,1e6)&&f(K+Z,0,1e12),"advance needs bounded nonnegative seconds");let Q=Z-ae,Se=K+Q;return ae=Se-K-Q,K=Se,ne(K,H)},seek(Z,H){return i(f(Z,0,1e12),"seek needs nonnegative seconds"),K=Z,ae=0,ne(K,H)},setLayer(Z){i(n(Z)&&o(Z.id),"handheld edits need an ID");let H=Y.findIndex(Se=>Se.id===Z.id),Q=h({...Y[H],...Z},Y[H]?.seed??y(j,Z.id));return i(H>=0||Y.length<32,"handheld layer budget reached"),oe=null,H>=0?Y[H]=Q:Y.push(Q),V},removeLayer:Z=>(Y=Y.filter(H=>H.id!==Z),oe=null,V),cancel:Z=>(W=W.filter(H=>H.id!==Z),pe=null,V),clear(){return W=[],pe=null,V},prune(Z){return i(f(Z,0,1e12),"prune needs nonnegative seconds"),pe=null,W=W.filter(H=>H.time+H.duration+(H.falloff&&H.propagationSpeed?H.falloff.outer/H.propagationSpeed:H.propagationSpeed?1/0:0)>Z),V},snapshot:J,restore:re,reset:()=>re(X),bind(Z){i(n(Z),"bind needs a mutable world");let H=Z.cameraImpulses;return Z.cameraImpulses=V,i(Z.cameraImpulses===V,"world must allow a live camera binding"),()=>{Z.cameraImpulses===V&&(H===void 0?delete Z.cameraImpulses:Z.cameraImpulses=H)}}});return V}let B=new WeakMap;function z(D){return D===void 0||D===!1?null:typeof D?.sample=="function"?D:(i(n(D),"expected a motion definition or live impulse sampler"),B.has(D)||B.set(D,F(D)),B.get(D))}function M(D={},L={},P){if(L.lockCamera)return null;let j=L.cameraImpulses??D.cameraImpulses??D.look?.cameraImpulses,U=z(j);if(!U)return null;let O=L.cameraImpulseTime??L.cameraTime??D.timeDomains?.read("camera").sampleTime??L.time??L.t??D.lookSnapshot?.time??U.time??0;return U.sample(O,{pose:P})}let S={recoil:{profile:"spring",space:"camera",duration:.42,frequency:17,damping:17,translation:[0,0,.12],rotation:[.045,0,.002]},crash:{profile:"spring",space:"impact",duration:1.7,frequency:5,damping:3.5,translation:[0,0,.42],rotation:[.012,.018,.018],lever:[0,.5,0],angularGain:.5,falloff:{inner:2,outer:24,power:1.5}},thunder:{profile:"shake",space:"impact",duration:3.4,frequency:1.8,damping:.7,attack:.12,translation:[0,.065,.035],rotation:[.004,.005,.003],falloff:{inner:0,outer:220,power:1.2},propagationSpeed:80}};function I(D,L={}){i(Object.hasOwn(S,D)&&n(L),"unknown preset");let P={...b(S[D]),...b(L)};return P.space==="impact"&&P.source===void 0&&P.direction===void 0&&(P.direction=[0,0,1]),P.source===void 0&&(delete P.falloff,delete P.propagationSpeed),R(P,"preset",0,1),x(P)}return Object.freeze({create:F,prepare:z,frame:M,preset:I,restore:D=>F(D.settings).restore(D)})})();typeof yu<"u"?yu.exports=gh:globalThis[Symbol.for("ink-studio.camera-impulses")]=gh});var Nm=xr((f3,df)=>{"use strict";var jm=(()=>{let e="ink-studio/binaural-profile",r=new WeakSet,a=Math.PI/180,i=_=>typeof _=="string"&&/^[a-f0-9]{64}$/.test(_),n=(_,A,w)=>Number.isFinite(_)&&_>=A&&_<=w,s=(_,A,w)=>Number.isSafeInteger(_)&&n(_,A,w),o=(_,A)=>_&&[Object.prototype,null].includes(Object.getPrototypeOf(_))&&Object.keys(_).every(w=>A.includes(w)),l=(_,A)=>_[0]*A[0]+_[1]*A[1]+_[2]*A[2],f=(_,A)=>[_[1]*A[2]-_[2]*A[1],_[2]*A[0]-_[0]*A[2],_[0]*A[1]-_[1]*A[0]],c=_=>{let A=Math.hypot(..._);return A?_.map(w=>w/A):[0,0,0]};function d(_,A){let w=_*a,k=A*a,T=Math.cos(k);return[Math.sin(w)*T,Math.sin(k),Math.cos(w)*T]}function u(_,A){if(!_||!A)return[0,0,1];let w=c(_.forward),k=c(f(w,_.up)),T=f(k,w),R=c(A.map((h,E)=>h-_.position[E]));return l(R,R)>0?[l(R,k),l(R,T),l(R,w)]:[0,0,1]}function m(_){if(r.has(_))return _;if(!o(_,["format","version","id","sampleRate","directions","transition","credit","sha256"])||_.format!==e||_.version!==1||typeof _.id!="string"||!/^[-\w.]{1,128}$/.test(_.id)||!s(_.sampleRate,8e3,96e3)||!Array.isArray(_.directions)||!s(_.directions.length,1,1024)||!n(_.transition??.012,0,.1)||_.credit!==void 0&&(typeof _.credit!="string"||_.credit.length>512)||_.sha256!==void 0&&!i(_.sha256))throw new TypeError("Invalid binaural impulse profile");let A=[],w=_.directions[0]?.left?.length;if(!s(w,1,512)||w*_.directions.length>196608)throw new RangeError("Binaural impulse profile exceeds its PCM budget");let k=Array.from(_.directions,R=>{let h=F=>Array.isArray(F)&&F.length===w&&Array.from(F).every(B=>n(B,-4,4));if(!o(R,["azimuth","elevation","left","right"])||!n(R.azimuth,-180,180)||!n(R.elevation,-90,90)||!h(R.left)||!h(R.right)||!R.left.some(Boolean)&&!R.right.some(Boolean))throw new TypeError("Invalid binaural impulse direction or ear samples");let E=d(R.azimuth,R.elevation);if(A.some(F=>l(F,E)>1-1e-10))throw new RangeError("Coincident binaural impulse directions");return A.push(E),Object.freeze({azimuth:R.azimuth,elevation:R.elevation,left:Object.freeze([...R.left]),right:Object.freeze([...R.right])})}),T=Object.freeze({..._,transition:_.transition??.012,directions:Object.freeze(k)});return r.add(T),T}function g(_,A){if(!_.byteLength||_.byteLength>12582912)throw new RangeError("Binaural profile exceeds its byte budget");return m({...JSON.parse(new TextDecoder().decode(_)),sha256:A})}function p(_){let{id:A,sampleRate:w,directions:k,transition:T,sha256:R,credit:h}=_;return{id:A,sampleRate:w,directions:k.length,frames:k[0].left.length,transition:T,...R&&{sha256:R},...h&&{credit:h}}}let v=_=>Math.abs(_)<1e-9?1:Math.sin(Math.PI*_)/(Math.PI*_);function x(_,A,w){if(A===1)return Float32Array.from(_);let k=new Float32Array(w),T=Math.min(1,.94/A),R=Math.min(48,Math.ceil(8/T));for(let h=0;h<w;h++){let E=h*A,F=Math.floor(E),B=0,z=0;for(let M=F-R+1;M<=F+R;M++){let S=M-E,I=v(S*T)*v(S/R);B+=(_[M]??0)*I,z+=I}k[h]=B/z*A}return k}function b(_,A){if(!s(A,8e3,192e3))throw new RangeError("Invalid binaural render sample rate");let w=_.sampleRate/A,k=Math.ceil(_.directions[0].left.length/w);if(k>1024)throw new RangeError("Resampled binaural impulse exceeds 1024 samples");let T=_.directions.map(({azimuth:h,elevation:E,left:F,right:B})=>({axis:d(h,E),left:x(F,w,k),right:x(B,w,k)}));function R(h){let E=new Float64Array(T.length),F=[1/0,1/0,1/0,1/0];for(let I=0;I<T.length;I++){let D=E[I]=Math.max(0,2-2*l(T[I].axis,h));if(D<1e-10||T.length===1){let{left:L,right:P}=T[I];return{left:L,right:P}}for(let L=0;L<4;L++)if(D<F[L]){F.splice(L,0,D),F.pop();break}}let B=Math.min(5,F[3]*1.25+1e-5),z=new Float32Array(k),M=new Float32Array(k),S=0;for(let I=0;I<T.length;I++){let D=E[I];if(D>=B)continue;let L=((1-D/B)/D)**2;S+=L;for(let P=0;P<k;P++)z[P]+=T[I].left[P]*L,M[P]+=T[I].right[P]*L}for(let I=0;I<k;I++)z[I]/=S,M[I]/=S;return{left:z,right:M}}return{kernel:R,length:k,transition:Math.round(_.transition*A)}}function y(_,A,w){let k=_.left.length,T=new Float32Array(k*2),R=new Float32Array(k),h=new Float32Array(k),E=new Float32Array(2),F=_,B=0,z=0,M=0,S=1,I;function D(P){if(A){let j=1-B/A;for(let U=0;U<k;U++)R[U]+=j*(F.left[U]-R[U]),h[U]+=j*(F.right[U]-h[U]);B=A}F=P}function L(P,j){I!==j&&(S=j>=22e3?1:1-Math.exp(-2*Math.PI*j/w),I=j),M+=S*(P-M),z=z?z-1:k-1,T[z]=T[z+k]=M;let U=0,O=0;if(B){let q=1-B--/A;for(let W=0;W<k;W++){let Y=T[z+W];U+=Y*(R[W]+q*(F.left[W]-R[W])),O+=Y*(h[W]+q*(F.right[W]-h[W]))}}else for(let q=0;q<k;q++){let W=T[z+q];U+=W*F.left[q],O+=W*F.right[q]}return E[0]=U,E[1]=O,E}return{set:D,process:L}}return Object.freeze({format:e,maxBytes:12582912,hash:i,axis:d,direction:u,compile:m,decode:g,describe:p,prepare:b,createFilter:y})})();typeof df<"u"?df.exports=jm:globalThis[Symbol.for("ink-studio.binaural-profile")]=jm});var Vm=xr((p3,pf)=>{"use strict";var Wm=(()=>{let e=2*Math.PI,t=.05;function r(l,f){if(f===2)return[l?-1:1,0,0];let c=l*e/f;return[Math.sin(c),0,-Math.cos(c)]}function a(l,f,c){let d=l[0]-f[0],u=l[2]-f[2];return c===2?d<0?1:0:d===0&&u===0?0:(Math.round(Math.atan2(d,-u)/e*c)+c)%c}let i=(l,f)=>l.map((c,d)=>c+f[d]*2),n=l=>l/Math.sqrt(1+4*l*l);function s({duration:l,offset:f=0,rate:c=1},d,u,m){return Math.max(0,Math.ceil(u*Math.min(m,l??1/0,(d.duration-f)/c)))}function o(l,f,c,d,{offset:u=0,rate:m=1,gain:g,cutoff:p=22e3},v,x=c){let b=d.sampleRate/v*m,y=u*d.sampleRate,_=p>=22e3?1:-Math.expm1(-e*p/v),A=Math.max(1,Math.min(x*.25,v*.006)),w=0;for(let k=0;k<c;k++){let T=y+k*b,R=Math.floor(T),h=d.sample(R),E=d.sample(R+1);w+=_*(h+(T-R)*(E-h)-w),f+k>=0&&(l[f+k]+=w*g*Math.min(1,(x-k)/A))}}return Object.freeze({monitorDelay:t,direction:r,sector:a,point:i,shape:n,grainFrames:s,addGrain:o})})();typeof pf<"u"?pf.exports=Wm:globalThis[Symbol.for("ink-studio.crowd-audio")]=Wm});var Hm=xr((m3,hf)=>{"use strict";var Xm=(()=>{let e=["maxVoices","reservedVoices","groups","stealFade","aggregation"],t=d=>d&&[Object.prototype,null].includes(Object.getPrototypeOf(d)),r=(d,u,m)=>Number.isSafeInteger(d)&&d>=u&&d<=m,a=d=>typeof d=="string"&&/^[A-Za-z0-9_][A-Za-z0-9._/-]{0,127}$/.test(d),i=d=>(d.priority===void 0||r(d.priority,-100,100))&&(d.protected===void 0||typeof d.protected=="boolean")&&(d.group===void 0||a(d.group));function n(d){if(!t(d)||Object.keys(d).some(b=>!["groups","sectors","maxPriority","grain","gain","bus"].includes(b)))throw TypeError("Invalid voice aggregation settings");let{groups:u,sectors:m=4,maxPriority:g=0,grain:p=.125,gain:v=.72,bus:x="effects"}=d;if(!Array.isArray(u)||!r(u.length,1,32)||!Array.from(u).every(a)||new Set(u).size!==u.length||!r(m,1,8)||!r(g,-100,0)||!Number.isFinite(p)||p<.025||p>.3||!Number.isFinite(v)||v<0||v>1||!["foley","effects","ambience"].includes(x))throw TypeError("Invalid voice aggregation settings");return Object.freeze({groups:Object.freeze([...u]),sectors:m,maxPriority:g,grain:p,gain:v,bus:x})}function s(d){if(!t(d)||Object.keys(d).some(x=>!e.includes(x)))throw TypeError("Invalid world voice budget");let{maxVoices:u=32,reservedVoices:m=Math.min(3,u-1),groups:g={},stealFade:p=.008,aggregation:v}=d;if(!r(u,1,128)||!r(m,0,u)||!t(g)||Object.keys(g).length>128||!Object.entries(g).every(([x,b])=>a(x)&&r(b,0,128))||!Number.isFinite(p)||p<0||p>.05)throw TypeError("Invalid world voice budget");return Object.freeze({maxVoices:u,reservedVoices:m,groups:Object.freeze({...g}),stealFade:p,...v!==void 0&&{aggregation:n(v)}})}function o(d){if(!t(d)||Object.keys(d).some(p=>!["cues","backgroundVoices","groups"].includes(p)))throw new TypeError("Invalid joint priority sound settings");let{cues:u,backgroundVoices:m,groups:g={}}=d;if(!Array.isArray(u)||!r(u.length,1,64)||!Array.from(u).every(p=>typeof p=="string"&&p.trim()&&p.length<=512)||new Set(u).size!==u.length||!r(m,0,128)||!t(g)||Object.keys(g).length>64||!Object.entries(g).every(([p,v])=>a(p)&&r(v,0,128)))throw new RangeError("Joint priorities need cue names and bounded background voice caps");return Object.freeze({cues:Object.freeze(u.slice()),backgroundVoices:m,groups:Object.freeze({...g})})}function l(d,u,m){if(!m)return{candidates:d,policy:u};let g=new Set(m.cues);return{candidates:d.map(p=>g.has(p.cue)?{...p,protected:!0,priority:100,priorityDirect:!0}:p),policy:{...u,reservedVoices:Math.max(u.reservedVoices,u.maxVoices-m.backgroundVoices),backgroundGroups:m.groups,aggregation:void 0}}}function f(d,u,m=!0){let g=[...d].sort((A,w)=>+!!w.protected-+!!A.protected||(w.priority??0)-(A.priority??0)||w.gain-A.gain||(m?+!!w.incumbent-+!!A.incumbent||(A.id<w.id?-1:A.id>w.id?1:0):0)),p=u.backgroundGroups,v=p&&new Map,x=new Set,b=new Map,y=new Map,_=0;for(let A of g){let{id:w,group:k}=A,T=y.get(k)??0,R=k!==void 0&&Object.hasOwn(u.groups,k)?u.groups[k]:1/0,h=v?.get(k)??0;T>=R&&!A.priorityDirect?b.set(w,"group-limit"):!A.protected&&p&&k!==void 0&&Object.hasOwn(p,k)&&h>=p[k]?b.set(w,"priority-group-limit"):x.size>=u.maxVoices?b.set(w,"voice-limit"):!A.protected&&_>=u.maxVoices-u.reservedVoices?b.set(w,"reserved"):(x.add(w),A.protected||(_++,p&&v.set(k,h+1)),y.set(k,T+1))}return Object.freeze({selected:x,rejected:b})}function c(d,u,m=!1,g=!0){let p=f(d,u,g),v=u.aggregation,x={...p,seats:0,overflow:new Set};if(!v||!v.gain)return x;let b=Math.min(v.sectors,u.maxVoices-Math.max(1,u.reservedVoices));if(b<=0)return x;let y=w=>w.mode==="cue"&&!w.protected&&w.position&&(w.queueDelay??(w.delay??0)+(w.startDelay??0))<=.5&&w.bus!=="dialogue"&&w.bus!=="music"&&v.groups.includes(w.group)&&(w.priority??0)<=v.maxPriority,_=d.filter(w=>!w.incumbent&&y(w));if(!m&&!_.some(w=>p.rejected.has(w.id)))return x;let A=f(d,{...u,maxVoices:u.maxVoices-b},g);return d.some(w=>!y(w)&&p.selected.has(w.id)&&!A.selected.has(w.id))?x:{...A,seats:b,overflow:new Set(_.filter(w=>A.rejected.has(w.id)).map(w=>w.id))}}return Object.freeze({compile:s,compilePriority:o,prioritize:l,select:f,selectWithTextures:c,validVoice:i})})();typeof hf<"u"?hf.exports=Xm:globalThis[Symbol.for("ink-studio.world-voice-budget")]=Xm});var Jm=xr((v3,mf)=>{"use strict";var Ym=(()=>{let e=r=>[Math.min(250,r*.1),Math.min(3200,r*.4)];function t(r,a){if(!a)return{low:0,mid:1,high:0};let i=o=>Math.max(1e-6,r[o]/a),n=i("mid"),s=o=>20*Math.log10(i(o)/n);return{low:s("low"),mid:n,high:s("high")}}return Object.freeze({crossovers:e,shelf:t})})();typeof mf<"u"?mf.exports=Ym:globalThis[Symbol.for("ink-studio.spatial-radiation")]=Ym});var Qm=xr((b3,vf)=>{"use strict";var Zm=(()=>{let e=2*Math.PI,t=.04,r=["breakaway","slip","catch"],a=(l,f,c)=>Number.isFinite(l)&&l>=f&&l<=c;function i(l,f,c){let d=Math.exp(Math.log(.001)/(c*l)),u=2*d*Math.cos(e*Math.min(f,l*.45)/l),m=d*d,g=0,p=0;return v=>{let x=v+u*g-m*p;return p=g,g=x,x}}function n(l){return l&&r.includes(l.phase)&&a(l.body,70,1800)&&a(l.decay,.025,.22)&&a(l.hardness,0,1)}let s=({phase:l,body:f,decay:c,hardness:d})=>JSON.stringify([l,f,c,d]);function o(l,f){if(!n(l)||!Number.isSafeInteger(f)||!a(f,8e3,192e3))throw new TypeError("Invalid stick-slip pulse recipe");let{phase:c,body:d,decay:u,hardness:m}=l,g=d*(c==="catch"?.71:c==="breakaway"?.92:1.12),p=u*(c==="slip"?.62:1),v=[1,1.62,2.39,3.82,5.37,8.53].map((A,w)=>{let k=g*A,T=i(f,k,p/(1+w*.31)),R=(.39+.58*m)**w*Math.sin(e*Math.min(k,f*.45)/f)/Math.sqrt(w+1);return{ring:T,level:R}}),x=Math.max(3,Math.round(f*(6e-4+.0027*(1-m)+(c==="catch"?.0014:0)))),b=new Float32Array(Math.ceil(p*f)),y=0;for(let A=0;A<b.length;A++){let w=A<x?Math.sin(Math.PI*A/x)**2:0,k=w*.12*m;for(let{ring:T,level:R}of v)k+=T(w/x)*R;b[A]=k*Math.min(1,(b.length-A-1)/(f*.006)),y=Math.max(y,Math.abs(b[A]))}let _=.78/(y||1);for(let A=0;A<b.length;A++)b[A]*=_;return{sampleRate:f,channels:1,samples:b}}return Object.freeze({monitorDelay:t,resonator:i,valid:n,key:s,render:o})})();typeof vf<"u"?vf.exports=Zm:globalThis[Symbol.for("ink-studio.contact-pulse")]=Zm});var tv=xr((g3,bf)=>{"use strict";var ev=(()=>{let e="ink-studio/directional-captions",t=(v,x)=>v&&typeof v=="object"&&!Array.isArray(v)&&Object.keys(v).every(b=>x.includes(b)),r=(v,x,b)=>Number.isSafeInteger(v)&&v>=x&&v<=b,a=v=>typeof v=="string"&&v.trim()&&v.length<=512,i=v=>a(v)&&v.length<=100&&!/[\x00-\x1f\x7f]/u.test(v),n=v=>Array.isArray(v)&&v.length===3&&v.every(Number.isFinite),s=(v,x)=>v.reduce((b,y,_)=>b+y*x[_],0),o=v=>{let x=Math.hypot(...v);return x>1e-6?v.map(b=>b/x):null},l=([v,x,b],[y,_,A])=>[x*A-b*_,b*y-v*A,v*_-x*y],f={ahead:"ahead",behind:"behind you",left:"to your left",right:"to your right",above:"above you",below:"below you","ahead-left":"ahead to your left","ahead-right":"ahead to your right","behind-left":"behind you to the left","behind-right":"behind you to the right"},c=v=>{let{rule:x,count:b,opening:y,direction:_}=v;return[b>1?(x.burstText??x.text)+" (\xD7"+b+")":x.text,y&&"through a doorway",Object.hasOwn(f,_)&&f[_]].filter(Boolean).join(" \xB7 ")},d=(v,x)=>{if(!v)throw new TypeError(x)};function u(v,x){if(!n(v)||!n(x?.position)||!n(x.forward)||!n(x.up))return null;let b=o(v.map((R,h)=>R-x.position[h])),y=o(x.forward),_=y&&o(l(y,x.up));if(!b||!_)return null;let A=l(_,y),w=s(b,A);if(w>=.574)return"above";if(w<=-.574)return"below";let k=Math.atan2(s(b,_),s(b,y)),T=(Math.round(k/(Math.PI/4))+8)%8;return["ahead","ahead-right","right","behind-right","behind","behind-left","left","ahead-left"][T]}function m(v,x){d(t(v,["format","version","rules","mergeMs","holdMs"])&&v.format===e&&v.version===1&&r(x,1,192e3)&&Array.isArray(v.rules)&&r(v.rules.length,1,512),"Expected a version 1 directional caption plan and a sample rate");let{rules:b,mergeMs:y=350,holdMs:_=1150}=v;d(r(y,0,1500)&&r(_,350,6e3)&&y<=_,"Caption mergeMs must fit the caption holdMs");let A=Math.round(y*x/1e3),w=Math.round(_*x/1e3),k=new Set,T=new Map,R=new Map;for(let h of b){d(t(h,["id","cues","families","text","burstText","priority"])&&typeof h.id=="string"&&/^[a-z][a-z0-9-]{0,63}$/.test(h.id)&&!k.has(h.id)&&i(h.text)&&(h.burstText===void 0||i(h.burstText))&&r(h.priority??0,-100,100)&&(h.cues!==void 0||h.families!==void 0),"Invalid directional caption rule"),k.add(h.id);let E=Object.freeze({id:h.id,text:h.text,burstText:h.burstText,priority:h.priority??0});for(let[F,B]of[[h.cues,T],[h.families,R]])if(F!==void 0){d(Array.isArray(F)&&r(F.length,1,128)&&F.every(a),"Invalid caption cue or family selectors");for(let z of F)d(!B.has(z),"More than one caption rule for "+z),B.set(z,E)}}return Object.freeze({merge:A,hold:w,rule:({cue:h,family:E})=>T.get(h)??R.get(E)})}function g(v,x,{from:b=0,to:y=Number.MAX_SAFE_INTEGER}={}){let _=new Map,A=[];for(let w of x.slice().sort((k,T)=>k.sample-T.sample)){let{sample:k,opening:T=null,direction:R=null,beatId:h,eventId:E,receipt:F}=w,B=v.rule(w);if(!B||!r(k,b,y-1))continue;let z=JSON.stringify([B.id,R,T]),M=_.get(z);(!M||k-M.first>v.merge)&&(M={rule:B,first:k,last:k,direction:R,opening:T,count:0,events:new Set,beatIds:new Set,receipts:[]},_.set(z,M),A.push(M)),M.last=k;let S=h??E;(S===void 0||!M.events.has(S))&&M.count++,S!==void 0&&M.events.add(S),h!==void 0&&M.beatIds.add(h),F!==void 0&&M.receipts.push(F)}return A.map(w=>({id:w.rule.id,text:c(w),startSample:w.first,endSample:Math.min(y,w.last+v.hold),lastSample:w.last,count:w.count,direction:w.direction,opening:w.opening,priority:w.rule.priority,beatIds:[...w.beatIds],receipts:w.receipts}))}function p(v,x){let b=m(v,x),y=new Map,_=[],A=E=>Math.round(E*x),w=[],k=0,T=-1;function R(E,F){for(let[z,M]of y)M.sample>E||(y.delete(z),h({...M,direction:u(M.at,F)}));let B=E-b.hold-b.merge;for(let z=_.length-1;z>=0;z--)_[z].sample<=B&&(_.splice(z,1),k++)}function h(E){b.rule(E)&&(_.push(E),_.length>4096&&_.shift(),k++)}return{stamp:A,advance:R,offers:E=>!!b.rule(E),queue(E,F){b.rule(F)&&(y.size>=4096&&y.delete(y.keys().next().value),y.set(E,F))},cancel(E){y.delete(E)},confirm(E,F){h({...E,direction:u(E.at,F)})},reset(){y.clear(),_.length=0,k++},read(E,F){return R(E,F),T!==k&&(w=g(b,_).map(B=>Object.freeze({...B,beatIds:Object.freeze(B.beatIds),receipts:Object.freeze(B.receipts)})),T=k),Object.freeze(w.filter(B=>B.startSample<=E&&B.endSample>E).sort((B,z)=>z.priority-B.priority||B.startSample-z.startSample))}}}return Object.freeze({format:e,compile:m,direction:u,group:g,live:p,validDirection:v=>Object.hasOwn(f,v)})})();typeof bf<"u"?bf.exports=ev:globalThis[Symbol.for("ink-studio.directional-captions")]=ev});var gf=xr((k3,Dc)=>{"use strict";var uv=(()=>{function e(t){if(!Number.isSafeInteger(t)||t<1||t>1048576||t&t-1)throw new RangeError("FFT length must be a power of two within the transform budget");let r=new Uint32Array(t),a=new Float64Array(t/2),i=a.slice();for(let n=1;n<t;n++)r[n]=r[n>>1]>>1|(n&1)*(t>>1);for(let n=0;n<a.length;n++){let s=2*Math.PI*n/t;a[n]=Math.cos(s),i[n]=Math.sin(s)}return(n,s,o,l,f)=>{for(let c=0;c<t;c++){if(c>=r[c])continue;let d=o+c*l,u=o+r[c]*l,m=n[d],g=s[d];n[d]=n[u],s[d]=s[u],n[u]=m,s[u]=g}for(let c=2;c<=t;c*=2){let d=c/2,u=t/c;for(let m=0;m<t;m+=c)for(let g=0;g<d;g++){let p=o+(m+g)*l,v=p+d*l,x=g*u,b=a[x],y=f*i[x],_=n[v]*b-s[v]*y,A=n[v]*y+s[v]*b;n[v]=n[p]-_,s[v]=s[p]-A,n[p]+=_,s[p]+=A}}}}return Object.freeze({axis:e})})();typeof Dc=="object"&&Dc.exports?Dc.exports=uv:globalThis[Symbol.for("ink-studio.fft")]=uv});var dv=xr((T3,Ki)=>{"use strict";var fv=(()=>{let e=typeof Ki=="object"&&Ki.exports?gf():globalThis[Symbol.for("ink-studio.fft")],t="ink-studio/room-impulse-capture",r=2*Math.PI,a=k=>Math.max(0,Math.min(1,k)),i=k=>.5-.5*Math.cos(Math.PI*a(k)),n=(k,T,R)=>Number.isFinite(k)&&k>=T&&k<=R,s=(k,T,R)=>Number.isInteger(k)&&n(k,T,R),o=k=>k&&[Object.prototype,null].includes(Object.getPrototypeOf(k)),l=(k,T)=>o(k)&&Object.keys(k).every(R=>T.includes(R)),f=k=>Math.min(262144,k*8),c=k=>s(k,8e3,96e3),d=(k,T)=>Math.round(k*T/1e3),u=(k,T,R)=>({sampleRate:k,channels:T,samples:R});function m(k={}){if(!l(k,["sampleRate","seconds","startHz","endHz","gain","lead","tail"]))throw new TypeError("Unknown room sweep settings");let{sampleRate:T=48e3,seconds:R=3,startHz:h=30,endHz:E=Math.min(2e4,T*.46),gain:F=.2,lead:B=.25,tail:z=2}=k;if(!c(T)||!n(R,.5,5)||!n(h,15,200)||!n(E,Math.max(1e3,8*h),T*.48)||!n(F,.005,.5)||!n(B,.1,1)||!n(z,.25,5))throw new RangeError("Invalid room sweep rate, frequency range, level or recording window");let M=Math.round(B*T),S=Math.round(R*T),I=Math.round(z*T);if(M+S+I+d(25,T)>1048576)throw new RangeError("Room sweep exceeds the capture frame budget");let D=new Float32Array(M+S+I),L=Math.round(.012*T),P=Math.log(E/h)/S,j=r*h/T/P;for(let U=0;U<S;U++){let O=i(Math.min(U,S-1-U)/L);D[M+U]=F*O*Math.sin(j*Math.expm1(P*U))}return{...u(T,1,D),start:M,length:S,ring:I,settings:{sampleRate:T,seconds:R,startHz:h,endHz:E,gain:F,lead:B,tail:z}}}function g(k,T,R,h,E=!1){if(!k||k.sampleRate!==T||![1,2].includes(k.channels)||!(k.samples instanceof Float32Array||k.samples instanceof Float64Array)||!s(k.samples.length/k.channels,1,R))throw new TypeError(h+" needs bounded mono or stereo PCM at the sweep sample rate");let F=0;for(let B of k.samples){if(!n(B,-1,1))throw new RangeError(h+" contains invalid PCM");F=Math.max(F,Math.abs(B))}if(E&&F>=.999)throw new RangeError(h+" clipped. Lower the input gain and record again");if(F<1e-6)throw new RangeError(h+" is silent");return F}function p(k,T){let R=e.axis(T),h=new Float64Array(T),E=h.slice(),F=h.slice(),B=h.slice();h.set(k.samples.subarray(k.start,k.start+k.length)),R(h,E,0,1,-1);let{sampleRate:z,settings:{startHz:M,endHz:S}}=k,I=0;for(let D=0;D<T;D++)I=Math.max(I,h[D]**2+E[D]**2);for(let D=0;D<T;D++){let L=Math.min(D,T-D)*z/T,j=i((L-M)/(M*.35))*i((S-L)/(S*.09))/(h[D]**2+E[D]**2+I*1e-7);h[D]*=j,E[D]*=-j}return function(L,P,j){F.fill(0),B.fill(0);for(let U=0;U<L.samples.length/L.channels;U++)F[U]=L.samples[U*L.channels+P];R(F,B,0,1,-1);for(let U=0;U<T;U++){let O=F[U],q=B[U];F[U]=O*h[U]-q*E[U],B[U]=O*E[U]+q*h[U]}return R(F,B,0,1,1),U=>F[(j+U+T)%T]/T}}function v(k,T,R){let h=T,E=0,F=0;for(let B=T;B<=R;B++){let z=Math.abs(k(B));F+=z*z,z>E&&(h=B,E=z)}return{at:h,peak:E,rms:Math.sqrt(F/(R-T+1))}}function x(k,{sweep:T,loopback:R,latencySamples:h,recordingStart:E,loopbackStart:F,maxLatencyMs:B=250}={}){let z=m(T),{sampleRate:M,start:S,length:I,ring:D}=z,L=k?.channels,P=E??S,j=F??S,U=d(B,M);if(!n(B,5,500)||!s(P,0,M*2)||!s(j,0,M*2)||(R===void 0?!s(h,0,U):h!==void 0))throw new RangeError("Supply a loopback recording or a known interface latency in samples and valid sweep offsets");let O=k?.samples?.length/L,q=R?.samples?.length/R?.channels,W=d(25,M),Y=Math.min(M*11,1048576-W),K=g(k,M,Y,"Room recording",!0);if(O<P+I+d(80,M))throw new RangeError("Room recording is missing the sweep end or its decay");if(R!==void 0&&(g(R,M,Y,"Loopback recording",!0),q<j+I+U||R.channels!==1))throw new RangeError("Loopback needs one channel and the full calibration window");let ae=2**Math.ceil(Math.log2(Math.max(O,q||0)+W)),te=p(z,ae),pe;if(R!==void 0){let H=v(te(R,0,j),0,U);if(H.at===U||H.peak<Math.max(1e-4,8*H.rms))throw new RangeError("No clear loopback peak inside the interface latency window");h=H.at,pe=H.peak}let oe=Math.min(D-h,O-P-I-h,f(M));if(oe<d(80,M))throw new RangeError("Leave at least 80 ms for the room decay after interface latency");let $=new Float32Array(oe*L),ne=0;for(let H=0;H<L;H++){let Q=te(k,H,P+h);for(let Se=0;Se<oe;Se++){let ge=Q(Se);$[Se*L+H]=ge,ne=Math.max(ne,Math.abs(ge))}}let G=H=>L===1?Math.abs($[H]):Math.max(Math.abs($[H*2]),Math.abs($[H*2+1])),J=v(G,0,Math.min(oe-1,d(160,M)));if(J.peak<Math.max(3e-5,4*J.rms))throw new RangeError("No clear direct arrival in the first 160 ms after latency correction");let X=J.at,re=Math.max(J.peak*.18,4*J.rms);for(let H=0;H<J.at;H++)if(G(H)>=re&&G(H)>G(H+1)&&(H===0||G(H)>=G(H-1))){X=v(G,H,Math.min(oe-1,H+d(.14,M))).at;break}if(oe-X<d(20,M))throw new RangeError("Leave more decay after the direct arrival");let V=Math.min(1,.98/ne);if(V<1)for(let H=0;H<$.length;H++)$[H]*=V;let Z=b(X,oe,M);return{response:u(M,L,$),edit:Z,report:{sampleRate:M,channels:L,frames:oe,latencySamples:h,latencyMs:1e3*h/M,calibration:R!==void 0?"loopback":"known",...pe!==void 0&&{loopbackPeak:pe},directSample:X,directMs:1e3*X/M,recordingPeak:K,scale:V,sweep:z.settings}}}function b(k,T,R){let h=(T-k)*1e3/R;return{directSample:k,directEndMs:1.5,splitMs:Math.min(55,h/2),crossfadeMs:Math.min(8,h/5),lengthMs:1e3*T/R,endFadeMs:Math.min(35,h/4)}}function y(k,T){let{sampleRate:R,channels:h,samples:E}=k??{},F=E?.length/h;if(!c(R))throw new TypeError("Invalid captured impulse rate");if(g(k,R,f(R),"Captured impulse"),!l(T,["directSample","directEndMs","splitMs","crossfadeMs","lengthMs","endFadeMs"]))throw new TypeError("Invalid room impulse edit");let{directSample:B,directEndMs:z,splitMs:M,crossfadeMs:S,lengthMs:I,endFadeMs:D}=T,L=d(I,R),P=B+d(z,R),j=B+d(M,R),U=d(S/2,R),O=j-U,q=j+U,W=d(D,R);if(!s(B,0,F-1)||!n(z,0,30)||!n(M,5,500)||!n(S,0,100)||!n(D,0,1e3)||!n(I,5,8e3)||!s(L,q+1,F)||O<=P||W>=L-P)throw new RangeError("Keep the early/tail crossfade between the direct-sound cut and the end of the impulse");let Y=new Float32Array(q*h),K=new Float32Array(L*h),ae=new Float32Array(L*h),te=Math.max(1,d(.5,R));for(let pe=P+1;pe<L;pe++){let oe=i((pe-P)/te)*(W?i((L-1-pe)/W):1),$=U?i((pe-O)/(q-O)):+(pe>=j);for(let ne=0;ne<h;ne++){let G=pe*h+ne,J=E[G]*oe;pe<q&&(Y[G]=J*(1-$)),K[G]=J*$,ae[G]=J}}return{early:u(R,h,Y),tail:u(R,h,K),wet:u(R,h,ae)}}function _(k={}){if(!l(k,["earlyGain","tailGain"]))throw new TypeError("Invalid captured room levels");let{earlyGain:T=1,tailGain:R=1}=k;if(!n(T,0,1)||!n(R,0,1))throw new RangeError("Captured room levels must be between zero and one");return{earlyGain:T,tailGain:R}}function A(k,T){return T===1?k:{...k,samples:k.samples.map(R=>R*T)}}function w(k,T){return{format:t,version:1,response:"response.wav",edit:{...k.edit},measurement:{...k.report},probeMix:_(T)}}return Object.freeze({format:t,sweep:m,measure:x,split:y,asset:w,mixSettings:_,level:A})})();typeof Ki=="object"&&Ki.exports?Ki.exports=fv:globalThis[Symbol.for("ink-studio.room-impulse-capture")]=fv});var $v=xr((Y3,Sf)=>{"use strict";var Vv=(()=>{let e=(n,s,o)=>Number.isSafeInteger(n)&&n>=s&&n<=o;function t(n={}){if(!n||typeof n!="object"||Array.isArray(n)||Object.keys(n).some(u=>!["region","layers","maxPixels","colorDelta","depthBias","tileSize"].includes(u)))throw new TypeError("Selective transparency needs a settings object");let{region:s=[0,0,1,1],layers:o=4,maxPixels:l=65536,colorDelta:f=.00784313725490196,depthBias:c=1e-4,tileSize:d=16}=n;if(!Array.isArray(s)||s.length!==4||!Array.from(s).every(u=>Number.isFinite(u)&&u>=0&&u<=1)||!s[2]||!s[3]||s[0]+s[2]>1||s[1]+s[3]>1||!e(o,2,8)||!e(l,1,1048576)||!e(d,4,64)||!Number.isFinite(f)||f<0||f>1||!Number.isFinite(c)||c<0||c>1)throw new RangeError("Invalid selective transparency region, layer or pixel budget, tile size, or tolerance");return{region:s.slice(),layers:o,maxPixels:l,colorDelta:f,depthBias:c,tileSize:d}}function r([n,s,o,l],f,c){let d=Math.floor(n*f),u=Math.floor(s*c);return[d,u,Math.ceil((n+o)*f)-d,Math.ceil((s+l)*c)-u]}let a=()=>({culledFragments:0,overlapPixels:0,crossingPixels:0,sortedPixels:0,layerBudgetPixels:0,fragmentBudgetPixels:0,pixelBudgetPixels:0});function i(n,s,o,l={}){let f=new Map,c=a(),d=n.tileSize;function u(g,p,v,x=1){let b=Math.floor(g/d)*d,y=Math.floor(p/d)*d,_=y*s+b,A=f.get(_);A||(A={x:b,y,width:Math.min(d,s-b),height:Math.min(d,o-y),...a()},f.set(_,A)),A[v]+=x,c[v]+=x}function m(g={}){return{mode:"selective",width:s,height:o,settings:n,...l,...c,...g,tiles:[...f.entries()].sort((p,v)=>p[0]-v[0]).map(([,p])=>p)}}return{record:u,finish:m,totals:c}}return{prepare:t,bounds:r,report:i}})();typeof Sf<"u"?Sf.exports=Vv:globalThis[Symbol.for("ink-studio.selective-transparency")]=Vv});var eb={};Np(eb,{Decompress:()=>a_,ZstdErrorCode:()=>$y,decompress:()=>r_});function r_(e,t){for(var r=[],a=+!t,i=0,n=0;e.length;){var s=Jv(e,a||t);if(typeof s=="object"){for(a?(t=null,s.w.length==s.u&&(r.push(t=s.w),n+=s.u)):(r.push(t),s.e=0);!s.l;){var o=Qv(e,s,t);o||Ct(5),t?s.e=s.y:(r.push(o),n+=o.length,Yv(s.w,0,o.length),s.w.set(o,s.w.length-o.length))}i=s.b+s.c*4}else i=s;e=e.subarray(i)}return Cf(r,n)}var Wy,Wt,qc,Vy,Wc,zf,Jo,Yv,$y,Ky,Ct,Hv,Xy,Jv,ni,Zo,Hy,Yy,Jy,Zy,Zv,Mf,Qy,Pf,e_,Yo,t_,Qv,Cf,a_,tb=gg(()=>{"use strict";Wy=ArrayBuffer,Wt=Uint8Array,qc=Uint16Array,Vy=Int16Array,Wc=Int32Array,zf=function(e,t,r){if(Wt.prototype.slice)return Wt.prototype.slice.call(e,t,r);(t==null||t<0)&&(t=0),(r==null||r>e.length)&&(r=e.length);var a=new Wt(r-t);return a.set(e.subarray(t,r)),a},Jo=function(e,t,r,a){if(Wt.prototype.fill)return Wt.prototype.fill.call(e,t,r,a);for((r==null||r<0)&&(r=0),(a==null||a>e.length)&&(a=e.length);r<a;++r)e[r]=t;return e},Yv=function(e,t,r,a){if(Wt.prototype.copyWithin)return Wt.prototype.copyWithin.call(e,t,r,a);for((r==null||r<0)&&(r=0),(a==null||a>e.length)&&(a=e.length);r<a;)e[t++]=e[r++]},$y={InvalidData:0,WindowSizeTooLarge:1,InvalidBlockType:2,FSEAccuracyTooHigh:3,DistanceTooFarBack:4,UnexpectedEOF:5},Ky=["invalid zstd data","window size too large (>2046MB)","invalid block type","FSE accuracy too high","match distance too far back","unexpected EOF"],Ct=function(e,t,r){var a=new Error(t||Ky[e]);if(a.code=e,Error.captureStackTrace&&Error.captureStackTrace(a,Ct),!r)throw a;return a},Hv=function(e,t,r){for(var a=0,i=0;a<r;++a)i|=e[t++]<<(a<<3);return i},Xy=function(e,t){return(e[t]|e[t+1]<<8|e[t+2]<<16|e[t+3]<<24)>>>0},Jv=function(e,t){var r=e[0]|e[1]<<8|e[2]<<16;if(r==3126568&&e[3]==253){var a=e[4],i=a>>5&1,n=a>>2&1,s=a&3,o=a>>6;a&8&&Ct(0);var l=6-i,f=s==3?4:s,c=Hv(e,l,f);l+=f;var d=o?1<<o:i,u=Hv(e,l,d)+(o==1&&256),m=u;if(!i){var g=1<<10+(e[5]>>3);m=g+(g>>3)*(e[5]&7)}m>2145386496&&Ct(1);var p=new Wt((t==1?u||m:t?0:m)+12);return p[0]=1,p[4]=4,p[8]=8,{b:l+d,y:0,l:0,d:c,w:t&&t!=1?t:p.subarray(12),e:m,o:new Wc(p.buffer,0,3),u,c:n,m:Math.min(131072,m)}}else if((r>>4|e[3]<<20)==25481893)return Xy(e,4)+8;Ct(0)},ni=function(e){for(var t=0;1<<t<=e;++t);return t-1},Zo=function(e,t,r){var a=(t<<3)+4,i=(e[t]&15)+5;i>r&&Ct(3);for(var n=1<<i,s=n,o=-1,l=-1,f=-1,c=n,d=new Wy(512+(n<<2)),u=new Vy(d,0,256),m=new qc(d,0,256),g=new qc(d,512,n),p=512+(n<<1),v=new Wt(d,p,n),x=new Wt(d,p+n);o<255&&s>0;){var b=ni(s+1),y=a>>3,_=(1<<b+1)-1,A=(e[y]|e[y+1]<<8|e[y+2]<<16)>>(a&7)&_,w=(1<<b)-1,k=_-s-1,T=A&w;if(T<k?(a+=b,A=T):(a+=b+1,A>w&&(A-=k)),u[++o]=--A,A==-1?(s+=A,v[--c]=o):s-=A,!A)do{var R=a>>3;l=(e[R]|e[R+1]<<8)>>(a&7)&3,a+=2,o+=l}while(l==3)}(o>255||s)&&Ct(0);for(var h=0,E=(n>>1)+(n>>3)+3,F=n-1,B=0;B<=o;++B){var z=u[B];if(z<1){m[B]=-z;continue}for(f=0;f<z;++f){v[h]=B;do h=h+E&F;while(h>=c)}}for(h&&Ct(0),f=0;f<n;++f){var M=m[v[f]]++,S=x[f]=i-ni(M);g[f]=(M<<S)-n}return[a+7>>3,{b:i,s:v,n:x,t:g}]},Hy=function(e,t){var r=0,a=-1,i=new Wt(292),n=e[t],s=i.subarray(0,256),o=i.subarray(256,268),l=new qc(i.buffer,268);if(n<128){var f=Zo(e,t+1,6),c=f[0],d=f[1];t+=n;var u=c<<3,m=e[t];m||Ct(0);for(var g=0,p=0,v=d.b,x=v,b=(++t<<3)-8+ni(m);b-=v,!(b<u);){var y=b>>3;if(g+=(e[y]|e[y+1]<<8)>>(b&7)&(1<<v)-1,s[++a]=d.s[g],b-=x,b<u)break;y=b>>3,p+=(e[y]|e[y+1]<<8)>>(b&7)&(1<<x)-1,s[++a]=d.s[p],v=d.n[g],g=d.t[g],x=d.n[p],p=d.t[p]}++a>255&&Ct(0)}else{for(a=n-127;r<a;r+=2){var _=e[++t];s[r]=_>>4,s[r+1]=_&15}++t}var A=0;for(r=0;r<a;++r){var w=s[r];w>11&&Ct(0),A+=w&&1<<w-1}var k=ni(A)+1,T=1<<k,R=T-A;for(R&R-1&&Ct(0),s[a++]=ni(R)+1,r=0;r<a;++r){var w=s[r];++o[s[r]=w&&k+1-w]}var h=new Wt(T<<1),E=h.subarray(0,T),F=h.subarray(T);for(l[k]=0,r=k;r>0;--r){var B=l[r];Jo(F,r,B,l[r-1]=B+o[r]*(1<<k-r))}for(l[0]!=T&&Ct(0),r=0;r<a;++r){var z=s[r];if(z){var M=l[z];Jo(E,r,M,l[z]=M+(1<<k-z))}}return[t,{n:F,b:k,s:E}]},Yy=Zo(new Wt([81,16,99,140,49,198,24,99,12,33,196,24,99,102,102,134,70,146,4]),0,6)[1],Jy=Zo(new Wt([33,20,196,24,99,140,33,132,16,66,8,33,132,16,66,8,33,68,68,68,68,68,68,68,68,36,9]),0,6)[1],Zy=Zo(new Wt([32,132,16,66,102,70,68,68,68,68,36,73,2]),0,5)[1],Zv=function(e,t){for(var r=e.length,a=new Wc(r),i=0;i<r;++i)a[i]=t,t+=1<<e[i];return a},Mf=new Wt(new Wc([0,0,0,0,16843009,50528770,134678020,202050057,269422093]).buffer,0,36),Qy=Zv(Mf,0),Pf=new Wt(new Wc([0,0,0,0,0,0,0,0,16843009,50528770,117769220,185207048,252579084,16]).buffer,0,53),e_=Zv(Pf,3),Yo=function(e,t,r){var a=e.length,i=t.length,n=e[a-1],s=(1<<r.b)-1,o=-r.b;n||Ct(0);for(var l=0,f=r.b,c=(a<<3)-8+ni(n)-f,d=-1;c>o&&d<i;){var u=c>>3,m=(e[u]|e[u+1]<<8|e[u+2]<<16)>>(c&7);l=(l<<f|m)&s,t[++d]=r.s[l],c-=f=r.n[l]}(c!=o||d+1!=i)&&Ct(0)},t_=function(e,t,r){var a=6,i=t.length,n=i+3>>2,s=n<<1,o=n+s;Yo(e.subarray(a,a+=e[0]|e[1]<<8),t.subarray(0,n),r),Yo(e.subarray(a,a+=e[2]|e[3]<<8),t.subarray(n,s),r),Yo(e.subarray(a,a+=e[4]|e[5]<<8),t.subarray(s,o),r),Yo(e.subarray(a),t.subarray(o),r)},Qv=function(e,t,r){var a,i=t.b,n=e[i],s=n>>1&3;t.l=n&1;var o=n>>3|e[i+1]<<5|e[i+2]<<13,l=(i+=3)+o;if(s==1)return i>=e.length?void 0:(t.b=i+1,r?(Jo(r,e[i],t.y,t.y+=o),r):Jo(new Wt(o),e[i]));if(!(l>e.length)){if(s==0)return t.b=l,r?(r.set(e.subarray(i,l),t.y),t.y+=o,r):zf(e,i,l);if(s==2){var f=e[i],c=f&3,d=f>>2&3,u=f>>4,m=0,g=0;c<2?d&1?u|=e[++i]<<4|(d&2&&e[++i]<<12):u=f>>3:(g=d,d<2?(u|=(e[++i]&63)<<4,m=e[i]>>6|e[++i]<<2):d==2?(u|=e[++i]<<4|(e[++i]&3)<<12,m=e[i]>>2|e[++i]<<6):(u|=e[++i]<<4|(e[++i]&63)<<12,m=e[i]>>6|e[++i]<<2|e[++i]<<10)),++i;var p=r?r.subarray(t.y,t.y+t.m):new Wt(t.m),v=p.length-u;if(c==0)p.set(e.subarray(i,i+=u),v);else if(c==1)Jo(p,e[i++],v);else{var x=t.h;if(c==2){var b=Hy(e,i);m+=i-(i=b[0]),t.h=x=b[1]}else x||Ct(0);(g?t_:Yo)(e.subarray(i,i+=m),p.subarray(v),x)}var y=e[i++];if(y){y==255?y=(e[i++]|e[i++]<<8)+32512:y>127&&(y=y-128<<8|e[i++]);var _=e[i++];_&3&&Ct(0);for(var A=[Jy,Zy,Yy],w=2;w>-1;--w){var k=_>>(w<<1)+2&3;if(k==1){var T=new Wt([0,0,e[i++]]);A[w]={s:T.subarray(2,3),n:T.subarray(0,1),t:new qc(T.buffer,0,1),b:0}}else k==2?(a=Zo(e,i,9-(w&1)),i=a[0],A[w]=a[1]):k==3&&(t.t||Ct(0),A[w]=t.t[w])}var R=t.t=A,h=R[0],E=R[1],F=R[2],B=e[l-1];B||Ct(0);var z=(l<<3)-8+ni(B)-F.b,M=z>>3,S=0,I=(e[M]|e[M+1]<<8)>>(z&7)&(1<<F.b)-1;M=(z-=E.b)>>3;var D=(e[M]|e[M+1]<<8)>>(z&7)&(1<<E.b)-1;M=(z-=h.b)>>3;var L=(e[M]|e[M+1]<<8)>>(z&7)&(1<<h.b)-1;for(++y;--y;){var P=F.s[I],j=F.n[I],U=h.s[L],O=h.n[L],q=E.s[D],W=E.n[D];M=(z-=q)>>3;var Y=1<<q,K=Y+((e[M]|e[M+1]<<8|e[M+2]<<16|e[M+3]<<24)>>>(z&7)&Y-1);M=(z-=Pf[U])>>3;var ae=e_[U]+((e[M]|e[M+1]<<8|e[M+2]<<16)>>(z&7)&(1<<Pf[U])-1);M=(z-=Mf[P])>>3;var te=Qy[P]+((e[M]|e[M+1]<<8|e[M+2]<<16)>>(z&7)&(1<<Mf[P])-1);if(M=(z-=j)>>3,I=F.t[I]+((e[M]|e[M+1]<<8)>>(z&7)&(1<<j)-1),M=(z-=O)>>3,L=h.t[L]+((e[M]|e[M+1]<<8)>>(z&7)&(1<<O)-1),M=(z-=W)>>3,D=E.t[D]+((e[M]|e[M+1]<<8)>>(z&7)&(1<<W)-1),K>3)t.o[2]=t.o[1],t.o[1]=t.o[0],t.o[0]=K-=3;else{var pe=K-(te!=0);pe?(K=pe==3?t.o[0]-1:t.o[pe],pe>1&&(t.o[2]=t.o[1]),t.o[1]=t.o[0],t.o[0]=K):K=t.o[0]}for(var w=0;w<te;++w)p[S+w]=p[v+w];S+=te,v+=te;var oe=S-K;if(oe<0){var $=-oe,ne=t.e+oe;$>ae&&($=ae);for(var w=0;w<$;++w)p[S+w]=t.w[ne+w];S+=$,ae-=$,oe=0}for(var w=0;w<ae;++w)p[S+w]=p[oe+w];S+=ae}if(S!=v)for(;v<p.length;)p[S++]=p[v++];else S=p.length;r?t.y+=S:p=zf(p,0,S)}else if(r){if(t.y+=u,v)for(var w=0;w<u;++w)p[w]=p[v+w]}else v&&(p=zf(p,v));return t.b=l,p}Ct(2)}},Cf=function(e,t){if(e.length==1)return e[0];for(var r=new Wt(t),a=0,i=0;a<e.length;++a){var n=e[a];r.set(n,i),i+=n.length}return r};a_=(function(){function e(t){this.ondata=t,this.c=[],this.l=0,this.z=0}return e.prototype.push=function(t,r){if(typeof this.s=="number"){var a=Math.min(t.length,this.s);t=t.subarray(a),this.s-=a}var i=t.length,n=i+this.l;if(!this.s){if(r){if(!n){this.ondata(new Wt(0),!0);return}n<5&&Ct(5)}else if(n<18){this.c.push(t),this.l=n;return}if(this.l&&(this.c.push(t),t=Cf(this.c,n),this.c=[],this.l=0),typeof(this.s=Jv(t))=="number")return this.push(t,r)}if(typeof this.s!="number"){if(n<(this.z||3)){r&&Ct(5),this.c.push(t),this.l=n;return}if(this.l&&(this.c.push(t),t=Cf(this.c,n),this.c=[],this.l=0),!this.z&&n<(this.z=t[this.s.b]&2?4:3+(t[this.s.b]>>3|t[this.s.b+1]<<5|t[this.s.b+2]<<13))){r&&Ct(5),this.c.push(t),this.l=n;return}else this.z=0;for(;;){var s=Qv(t,this.s);if(s)this.ondata(s,!1),Yv(this.s.w,0,s.length),this.s.w.set(s,this.s.w.length-s.length);else{r&&Ct(5);var o=t.subarray(this.s.b);this.s.b=0,this.c.push(o),this.l+=o.length;return}if(this.s.l){var l=t.subarray(this.s.b);this.s=this.s.c*4,this.push(l,r);return}}}else r&&Ct(5)},e})()});var fb=xr((kk,jf)=>{"use strict";var ub=(()=>{let c=[4,5,6,8,9,10],d=2047,u=512,m=-64,g=7,p=Float64Array.from({length:u},(h,E)=>2**(E/u)),v=Float64Array.from({length:65536/u},(h,E)=>2**(m+E));function x(h){if(!Number.isSafeInteger(h)||h<0||h>4e6)throw new RangeError("Invalid splat codec row count");return 8+16*(h*4+Math.ceil(h/2048))}function b(h){return v[h>>>9]*p[h&u-1]}function y(h,E,F){let B=h*(2/d)-1,z=E*(2/d)-1,M=1-Math.abs(B)-Math.abs(z);if(M<0){let I=B;B=(1-Math.abs(z))*Math.sign(B||1),z=(1-Math.abs(I))*Math.sign(z||1)}let S=1/Math.sqrt(B*B+z*z+M*M);F[0]=B*S,F[1]=z*S,F[2]=M*S}function _(h,E,F,B,z){let M=h[E+4],S=h[E+5],I=h[E+6],D=h[E+8],L=h[E+9],P=h[E+10],j=M+D+P,U=M*M+D*D+P*P+2*(S*S+I*I+L*L),O=j/3,q=Math.sqrt(Math.max(0,1.5*(U-j*O))),W=M-O,Y=D-O,K=P-O,ae=W*(Y*K-L*L)-S*(S*K-I*L)+I*(S*L-I*Y)<0?-1:1,te=O-ae*q/3,pe=O+ae*q*(2/3),oe=Math.round((Math.log2(te)-m)*u),$=Math.round((Math.log2(pe)-m)*u);if(!(oe>=0&&oe<=65535&&$>=0&&$<=65535))return!1;let ne=M-te,G=D-te,J=P-te,X=ne,re=S,V=I;Math.abs(G)>Math.abs(ne)&&Math.abs(G)>=Math.abs(J)?(X=S,re=G,V=L):Math.abs(J)>Math.abs(ne)&&(X=I,re=L,V=J);let Z=Math.abs(X)+Math.abs(re)+Math.abs(V);Z&&(X/=Z,re/=Z,V/=Z),V<0&&(X=-X,re=-re);let H=Math.round((X*.5+.5)*d),Q=Math.round((re*.5+.5)*d);y(H,Q,B),[X,re,V]=B;let Se=b(oe),ge=b($),xe=ge-Se,ye=Math.fround(Se+xe*X*X)-M,Te=Math.fround(Se+xe*re*re)-D,Fe=Math.fround(Se+xe*V*V)-P,Re=Math.fround(xe*X*re)-S,Oe=Math.fround(xe*X*V)-I,je=Math.fround(xe*re*V)-L;if(!(ye*ye+Te*Te+Fe*Fe+2*(Re*Re+Oe*Oe+je*je)<=F*F*U))return!1;let Ue=X*(M*X+S*re+I*V)+re*(S*X+D*re+L*V)+V*(I*X+L*re+P*V);return Math.abs(ge-Ue)>Math.min(ge,Ue)*.01?!1:(z[0]=H|Q<<11,z[1]=oe,z[2]=$,!0)}function A(h,E,F,B,z,M,S,I){if(!z||B<8)return 0;let{mask:D,axes:L,plane:P,axis:j,direction:U,result:O}=I,q=Math.ceil(B/8),W=0;for(let oe of c){let $=F*16+oe;for(let ne=1;ne<B;ne++)if(E[$+ne*16]!==E[$]){W++;break}}let Y=W*4*B+(6-W)*4+6;if(1+q+g*B>=Y)return 0;D.fill(0,0,q);let K=0;for(let oe=0,$=F*16;oe<B;oe++,$+=16)_(h,$,z,U,O)&&(D[oe>>>3]|=1<<(oe&7),L[K]=O[0],P[K]=O[1],j[K++]=O[2]);let ae=B-K,te=1+q+g*K+24*ae;if(K===0||te>=Y)return 0;let pe=S;M[S++]=3,M.set(D.subarray(0,q),S),S+=q;for(let oe=0;oe<K;oe++)M[S+oe]=L[oe],M[S+K+oe]=L[oe]>>>8,M[S+2*K+oe]=L[oe]>>>16,M[S+3*K+oe]=P[oe],M[S+4*K+oe]=P[oe]>>>8,M[S+5*K+oe]=j[oe],M[S+6*K+oe]=j[oe]>>>8;S+=g*K;for(let oe of c){let $=0;for(let ne=0,G=F*16+oe;ne<B;ne++,G+=16){if(D[ne>>>3]&1<<(ne&7))continue;let J=E[G];M[S+$]=J,M[S+ae+$]=J>>>8,M[S+2*ae+$]=J>>>16,M[S+3*ae+$]=J>>>24,$++}S+=4*ae}return S-pe}function w(h,E,F,B,z,M,S){let I=Math.ceil(F/8);if(E+I>h.length)throw new RangeError("Truncated splat covariance mask");if(F%8&&h[E+I-1]>>>F%8)throw new TypeError("Invalid splat covariance mask");let D=0;for(let W=0;W<I;W++){let Y=h[E+W];for(;Y;)Y&=Y-1,D++}let L=F-D,P=E+I,j=P+g*D,U=j+24*L;if(U>h.length)throw new RangeError("Truncated splat covariance payload");for(let W=0;W<D;W++)if(h[P+2*D+W]>=64)throw new TypeError("Invalid splat covariance direction");if(!M)return U;let O=0,q=0;for(let W=0,Y=B*16;W<F;W++,Y+=16)if(h[E+(W>>>3)]&1<<(W&7)){let K=k(h,P,D,O,3);y(K&d,K>>>11,S);let ae=b(k(h,P+3*D,D,O,2)),pe=b(k(h,P+5*D,D,O,2))-ae,[oe,$,ne]=S;M[Y+4]=ae+pe*oe*oe,M[Y+5]=pe*oe*$,M[Y+6]=pe*oe*ne,M[Y+8]=ae+pe*$*$,M[Y+9]=pe*$*ne,M[Y+10]=ae+pe*ne*ne,O++}else{for(let K=0;K<c.length;K++)z[Y+c[K]]=k(h,j+K*4*L,L,q,4);q++}return U}function k(h,E,F,B,z){let M=0;for(let S=0;S<z;S++)M|=h[E+F*S+B]<<8*S;return M}function T(h,E=h?.length/16,{maxPositionError:F=1e-4,maxCovarianceError:B=.004}={}){if(!(h instanceof Float32Array)||!Number.isSafeInteger(E)||E<0||E>4e6||E*16>h.length)throw new RangeError("Splat codec needs native rows and a valid count");if(!Number.isFinite(F)||F<0)throw new RangeError("Splat codec position error must be finite and nonnegative");if(!Number.isFinite(B)||B<0||B>.05)throw new RangeError("Splat codec covariance error must be in [0, 0.05]");let z=Math.min(E,2048),M=B&&{mask:new Uint8Array(Math.ceil(z/8)),axes:new Uint32Array(z),plane:new Uint16Array(z),axis:new Uint16Array(z),direction:[0,0,0],result:[0,0,0]},S=new Uint8Array(z*16*4+16+24),I=new DataView(S.buffer),D=new Uint32Array(h.buffer,h.byteOffset,E*16),L=new Uint16Array(z),P=[],j=8;for(let W=0;W<E;W+=2048){let Y=Math.min(2048,E-W),K=0,ae=!1;for(let te=0;te<16;te++){if(te===4){let V=A(h,D,W,Y,B,S,K,M);K+=V,ae=V>0}if(ae&&c.includes(te))continue;let pe=W*16+te,oe=D[pe],$=!0,ne=h[pe],G=ne,J=te<3;for(let V=0,Z=pe;V<Y;V++,Z+=16)if(D[Z]!==oe&&($=!1),J){let H=h[Z];if(!Number.isFinite(H))throw new TypeError("Splat position must be finite");ne=Math.min(ne,H),G=Math.max(G,H)}if($){S[K++]=0,I.setUint32(K,oe,!0),K+=4;continue}let X=(G-ne)/65535,re=J&&Y>4&&F>0&&X>0&&X*.5<=F;if(re)for(let V=0,Z=pe;V<Y;V++,Z+=16){let H=h[Z],Q=Math.round((H-ne)/X);if(Object.is(H,-0)||Math.abs(Math.fround(ne+Q*X)-H)>F){re=!1;break}L[V]=Q}if(re){S[K++]=2,I.setFloat32(K,ne,!0),I.setFloat32(K+4,G,!0),K+=8;let V=0;for(let Z=0;Z<Y;Z++){let H=L[Z],Q=(H-V+32768&65535)-32768,Se=Q<<1^Q>>31;S[K+Z]=Se,S[K+Y+Z]=Se>>>8,V=H}K+=2*Y}else{S[K++]=1;for(let V=0,Z=pe;V<Y;V++,Z+=16){let H=D[Z];S[K+V]=H,S[K+Y+V]=H>>>8,S[K+2*Y+V]=H>>>16,S[K+3*Y+V]=H>>>24}K+=4*Y}}P.push(S.slice(0,K)),j+=K}let U=new Uint8Array(j),O=new DataView(U.buffer);O.setUint32(0,826495561,!0),O.setUint32(4,E,!0);let q=8;for(let W of P)U.set(W,q),q+=W.length;return U}function R(h,{maxRows:E=4e6,expectedCount:F}={}){if(!(h instanceof Uint8Array)||h.length<8)throw new TypeError("Invalid splat codec header");if(!Number.isSafeInteger(E)||E<0||E>4e6)throw new RangeError("Invalid splat codec row limit");let B=new DataView(h.buffer,h.byteOffset,h.byteLength);if(B.getUint32(0,!0)!==826495561)throw new TypeError("Unsupported splat codec format");let z=B.getUint32(4,!0);if(z>E)throw new RangeError("Splat codec row limit exceeded");if(F!==void 0){if(!Number.isSafeInteger(F)||F<0||F>4e6)throw new RangeError("Invalid expected splat row count");if(z!==F)throw new RangeError(`Expected ${F} splat rows, got ${z}`)}function M(I,D){let L=8,P=[0,0,0];for(let j=0;j<z;j+=2048){let U=Math.min(2048,z-j),O=!1;for(let q=0;q<16;q++){if(O&&c.includes(q))continue;let W=h[L++];if(q===4&&W===3){L=w(h,L,U,j,I,D,P),O=!0;continue}let Y=j*16+q;if(W===0){if(L+4>h.length)throw new RangeError("Truncated splat codec column");let K=B.getUint32(L,!0);if(q<3&&(K&2139095040)===2139095040)throw new TypeError("Splat position must be finite");if(I)for(let ae=0;ae<U;ae++)I[Y+ae*16]=K;L+=4}else if(W===1){if(L+4*U>h.length)throw new RangeError("Truncated splat codec column");if(I||q<3)for(let K=0;K<U;K++){let ae=h[L+K]|h[L+U+K]<<8|h[L+2*U+K]<<16|h[L+3*U+K]<<24;if(!I&&(ae&2139095040)===2139095040)throw new TypeError("Splat position must be finite");I&&(I[Y+K*16]=ae)}L+=4*U}else if(q<3&&W===2){if(L+8+2*U>h.length)throw new RangeError("Truncated splat codec column");let K=B.getFloat32(L,!0),ae=B.getFloat32(L+4,!0);if(!Number.isFinite(K)||!Number.isFinite(ae)||K>=ae)throw new TypeError("Invalid splat position bounds");if(L+=8,D){let te=(ae-K)/65535,pe=0;for(let oe=0;oe<U;oe++){let $=h[L+oe]|h[L+U+oe]<<8;pe=pe+($>>>1^-($&1))&65535,D[Y+oe*16]=K+pe*te}}L+=2*U}else throw new TypeError("Invalid or missing splat codec column")}}if(L!==h.length)throw new TypeError("Unexpected trailing splat codec data")}M(null,null);let S=new Float32Array(z*16);return M(new Uint32Array(S.buffer),S),{data:S,count:z}}return Object.freeze({encode:T,decode:R,maxEncodedBytes:x,version:1})})();typeof jf<"u"?jf.exports=ub:globalThis[Symbol.for("ink-studio.splat-codec")]=ub});var Y_={};Np(Y_,{bakeObjectTexels:()=>Ub,captureCamera:()=>Hn,captureRoomSweep:()=>mv,compileGaussianMaterials:()=>Sh,compileGaussianPartProxies:()=>ch,connectShowBridge:()=>ad,createBrowserSimulationWorkers:()=>Gv,createCameraAtlas:()=>Bv,createColumnMeltMap:()=>Cm,createComparisonRenderer:()=>jc,createDrawingInput:()=>Im,createGaussianColorInspector:()=>xb,createGaussianMaterialPainter:()=>bb,createLiveAudioRouter:()=>Kf,createLtcDecoder:()=>Qf,createMidiBeatClock:()=>Jf,createMidiTimecode:()=>Yf,createObjectTexelEditor:()=>Gb,createPixelLightingPass:()=>Vo,createProjectionMapper:()=>td,createRenderer:()=>en,createSpatialAudioPlayer:()=>lv,createSplatInstances:()=>tm,createSplatMaskPainter:()=>vb,createSplatPipeline:()=>wc,createSurfacePipeline:()=>Zn,createTransition:()=>Fm,createTransitionComposer:()=>$i,createTransitionPlayback:()=>Tm,createViewerInput:()=>wn,createWebGPUGraph:()=>Uc,decodeBinauralProfile:()=>Um,decodeGaussianPly:()=>Xc,decodeGaussianSplat:()=>Bf,decodeGaussianSpz:()=>Hc,decodeSceneryPack:()=>Xb,default:()=>en,defineTransition:()=>Fc,editObjectTexels:()=>jb,encodeGaussianTurntableNormalPNG:()=>jh,encodeGaussianTurntablePNG:()=>Oh,gaussianGltfWorld:()=>Mb,gaussianSplatWorld:()=>Of,gaussianSwatchJump:()=>yb,gltfAssetPart:()=>zb,mountCausalInspection:()=>jv,mountComparisonView:()=>Cv,mountLinkedViews:()=>Ev,mountSimulationBranches:()=>Iv,mountSpriteCelPreview:()=>Av,patchDmx:()=>rd,pixelShaderSources:()=>_c,planWebGPUGraph:()=>Rf,projectionHomography:()=>rl,projectionPoint:()=>ed,readTimecode:()=>Ji,renderColumnMelt:()=>Dm,requestRoomCaptureInput:()=>hv,roomImpulseCapture:()=>xf,sampleLinkClock:()=>Zf,splatShaderSources:()=>qi,timecodeAt:()=>tl,transitionEasings:()=>km,transitionPresets:()=>Sm,transitionShaders:()=>ym});var Wp=yr(qp(),1),qo=Wp.default??globalThis[Symbol.for("ink-studio.gaussian-filter")];var Kp=yr($p(),1),Xn=Kp.default??globalThis[Symbol.for("ink-studio.surface-history")],yg=`#version 300 es
precision highp float;
precision highp int;
uniform highp sampler2D u_current,u_currentOwner,u_currentDepth,u_previous,u_previousOwner,u_previousDepth;
uniform mat4 u_inverseView,u_oldView,u_oldProjection;
uniform vec2 u_depthRange,u_oldDepthRange,u_oldClip;
uniform vec4 u_camera; // tangent, aspect, orthographic, previous tangent
uniform float u_weight,u_tolerance;
uniform bool u_valid,u_hold;
layout(location=0) out vec4 color;
layout(location=1) out vec4 owner;
layout(location=2) out vec4 depth;
layout(location=3) out vec4 receipt;
bool validDepth(vec4 packed){
  float sum=packed.r+packed.g+packed.b;
  return packed.a>.5&&sum>0.&&sum<3.;
}
float unpackDepth(vec4 p,vec2 range){
  return mix(range.x,range.y,dot(round(p.rgb*255.),vec3(1,256,65536))/16777215.);
}
void main(){
  ivec2 p=ivec2(gl_FragCoord.xy),size=textureSize(u_current,0);
  color=texelFetch(u_current,p,0);
  owner=texelFetch(u_currentOwner,p,0);
  depth=texelFetch(u_currentDepth,p,0);
  receipt=u_hold?color:vec4(0,0,0,1);
  if(!u_valid)return;
  if(owner.a<.5||!validDepth(depth)){receipt.r=2./255.;return;}
  float z=unpackDepth(depth,u_depthRange);
  vec2 ndc=(vec2(p)+.5)/vec2(size)*2.-1.;
  vec3 local=vec3(ndc*u_camera.x*vec2(u_camera.y,1.)*(u_camera.z>.5?1.:z),-z);
  vec4 old=u_oldView*(u_inverseView*vec4(local,1.)), clip=u_oldProjection*old;
  float expected=-old.z;
  if(expected<u_oldClip.x||expected>u_oldClip.y||clip.w<=0.){receipt.r=3./255.;return;}
  ivec2 q=ivec2(floor((clip.xy/clip.w*.5+.5)*vec2(size)));
  if(any(lessThan(q,ivec2(0)))||any(greaterThanEqual(q,size))){receipt.r=3./255.;return;}
  vec4 priorOwner=texelFetch(u_previousOwner,q,0);
  if(priorOwner.a<.5||any(notEqual(round(priorOwner.rgb*255.),round(owner.rgb*255.)))){receipt.r=4./255.;return;}
  vec4 past=texelFetch(u_previousDepth,q,0);
  float units=2.*u_camera.w*(u_camera.z>.5?1.:expected)/float(size.y);
  if(!validDepth(past)||abs(unpackDepth(past,u_oldDepthRange)-expected)>max(.0001,u_tolerance*units)){
    receipt.r=5./255.;return;
  }
  vec4 prior=texelFetch(u_previous,q,0);
  color=u_hold?vec4(prior.rgb,color.a):mix(color,prior,u_weight);
  if(!u_hold)receipt.r=1./255.;
}`;function vu(e,{target:t,program:r,textureUnit:a,fullscreen:i}){let n=[t(4),t(4)],s=r(yg),o,l=0,f,c=new WeakMap,d=1,u;return{clear(){o=void 0},labels(m){return(u!==m||d>12582912)&&(o=void 0,u=m,c=new WeakMap,d=m+1),g=>{let p=g.vertices.length/15,v=c.get(g);if(v?.triangles===p)return v.first;if(d+p>16777215)throw new RangeError("Surface history exceeds its 24-bit owner budget");let x=d;return c.set(g,{first:x,triangles:p}),d+=p,x}},resolve(m,g,p,v,x,{cut:b=!1,capture:y=!1,hold:_=!1}={}){let{w:A,h:w,camera:k}=p,T=Xn.resets(o,p,v,b),R=o?.camera??k,h=n[1-l],E=n[l];h.resize(A,w),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),a(1,m),a(2,g.textures[1]),a(3,g.textures[2]),a(5,T?m:E.textures[_?3:0]),a(6,T?g.textures[1]:E.textures[1]),a(7,T?g.textures[2]:E.textures[2]);let F=e.isEnabled(e.DITHER);if(e.disable(e.DITHER),i(s,h.framebuffer,A,w,{u_current:1,u_currentOwner:2,u_currentDepth:3,u_previous:5,u_previousOwner:6,u_previousDepth:7,u_inverseView:x,u_oldView:R.view,u_oldProjection:R.projection,u_depthRange:k.depthRange,u_oldDepthRange:R.depthRange,u_oldClip:[R.clipNear,R.clipFar],u_camera:[k.tangent,k.aspect,+k.ortho,R.tangent],u_valid:!T,u_hold:_,u_weight:v.weight,u_tolerance:v.depthPixels}),F&&e.enable(e.DITHER),o={...p,key:v.key},l=1-l,!y)return{texture:h.textures[0]};f?.length!==A*w*4&&(f=new Uint8Array(A*w*4)),e.readBuffer(e.COLOR_ATTACHMENT3),e.readPixels(0,0,A,w,e.RGBA,e.UNSIGNED_BYTE,f);let B=Uint8Array.from({length:A*w},(z,M)=>f[((w-1-Math.floor(M/A))*A+M%A)*4]);return{texture:h.textures[0],report:Xn.summary(B,A,w,T)}}}}var _g=`#version 300 es
precision highp float;
precision highp int;
uniform highp sampler2D u_native,u_depth,u_taps,u_tapDepth,u_past,u_pastDepth,u_rows,u_locks;
uniform mat4 u_inverseView,u_oldView,u_oldProjection;
uniform vec4 u_camera; // tangent, aspect, orthographic, old tangent
uniform vec2 u_depthRange,u_oldDepthRange,u_oldClip;
uniform ivec4 u_region;
uniform int u_count;
uniform bool u_history,u_hasLocks;
uniform float u_temporal,u_spatial,u_depthPixels,u_maxMotion;
layout(location=0) out vec4 owner;
layout(location=1) out vec4 decision;
layout(location=2) out vec4 depth;

int rowOf(vec4 id) { return int(dot(round(id.rgb*255.),vec3(1,256,65536)))-1; }
bool inGrid(ivec2 p,ivec2 size) { return all(greaterThanEqual(p,ivec2(0)))&&all(lessThan(p,size)); }
bool inRegion(ivec2 p) { return all(greaterThanEqual(p,u_region.xy))&&all(lessThan(p,u_region.xy+u_region.zw)); }
bool locked(ivec2 p) { return u_hasLocks && texelFetch(u_locks,p,0).r>.5; }
vec4 rowData(int row) {
  return row>=0&&row<u_count ? texelFetch(u_rows,ivec2(row&511,row>>9),0) : vec4(0);
}
int labelOf(int row,vec4 packed) {
  return row>=0 ? int(rowData(row).x) : packed.a>.5 ? -1 : 0;
}
float depthOf(vec4 packed,vec2 range) {
  return mix(range.x,range.y,dot(round(packed.rgb*255.),vec3(1,256,65536))/16777215.);
}
bool reproject(vec2 position,float z,vec3 move,ivec2 size,out ivec2 q,out float expected,out float tolerance) {
  vec2 ndc=position/vec2(size)*2.-1.;
  vec3 local=vec3(ndc*u_camera.x*vec2(u_camera.y,1.)*(u_camera.z>.5?1.:z),-z);
  vec4 old=u_oldView*(u_inverseView*vec4(local,1.)+vec4(move,0.));
  vec4 clip=u_oldProjection*old;
  expected=-old.z;
  if (clip.w<=0. || expected<u_oldClip.x || expected>u_oldClip.y) return false;
  vec2 previous=(clip.xy/clip.w*.5+.5)*vec2(size);
  q=ivec2(floor(previous));
  tolerance=max(.0001,u_depthPixels*2.*u_camera.w*(u_camera.z>.5?1.:expected)/float(size.y));
  return inGrid(q,size)&&inRegion(q)&&!locked(q)&&length(previous-position)<=u_maxMotion;
}

void main() {
  ivec2 p=ivec2(gl_FragCoord.xy), size=textureSize(u_native,0);
  owner=texelFetch(u_native,p,0); depth=texelFetch(u_depth,p,0);
  decision=vec4(0);
  if (!inRegion(p)) return;
  int center=labelOf(rowOf(owner),depth);
  decision.ba=vec2(max(0,center))/255.;
  if (locked(p)) return;
  int labels[4], rows[4], votes[4];
  vec4 ids[4], depths[4];
  bool selected=center>0, differs=false;
  for (int i=0;i<4;i++) {
    ivec2 tap=p*2+ivec2(i&1,i>>1);
    ids[i]=texelFetch(u_taps,tap,0); depths[i]=texelFetch(u_tapDepth,tap,0);
    rows[i]=rowOf(ids[i]); labels[i]=labelOf(rows[i],depths[i]);
    selected=selected||labels[i]>0; differs=differs||labels[i]!=center;
  }
  if (!selected||!differs) return;
  for (int i=0;i<4;i++) {
    votes[i]=0;
    for (int j=0;j<4;j++) if (labels[i]==labels[j]) votes[i]++;
  }

  // A 3:1 or 4:0 result is new evidence. In particular, a newly covered
  // pixel or a newly exposed gap can take effect without waiting for history.
  for (int i=0;i<4;i++) if (votes[i]>=3) {
    if (labels[i]!=center) {
      owner=ids[i]; depth=depths[i]; decision.rg=vec2(float(i+1),4.)/255.;
      decision.a=float(max(0,labels[i]))/255.;
    }
    return;
  }

  ivec4 neighbors=ivec4(999999);
  for (int i=0;i<4;i++) {
    ivec2 q=p+ivec2(i==0?-1:i==1?1:0,i==2?-1:i==3?1:0);
    if (inGrid(q,size)) neighbors[i]=labelOf(rowOf(texelFetch(u_native,q,0)),texelFetch(u_depth,q,0));
  }
  // The nearest visible patch provides one shared motion anchor for both
  // sides. Giving every tap its own history vote can find both old owners and
  // cancel the hold at exactly the edges that need it.
  int favored=-999999;
  if (u_history && u_temporal>0.) {
    int anchor=-1;
    for (int i=0;i<4;i++) if (rows[i]>=0&&depths[i].a>.5) {
      if (anchor<0||depthOf(depths[i],u_depthRange)<depthOf(depths[anchor],u_depthRange)) anchor=i;
    }
    ivec2 q;
    float expected,tolerance;
    vec2 position=vec2(p)+.5;
    if (anchor>=0 && reproject(position,depthOf(depths[anchor],u_depthRange),rowData(rows[anchor]).yzw,size,q,expected,tolerance)) {
      vec4 oldDepth=texelFetch(u_pastDepth,q,0);
      int old=labelOf(rowOf(texelFetch(u_past,q,0)),oldDepth);
      if (old==0 && oldDepth.a<.5) favored=0;
      else for (int i=0;i<4;i++) if (rows[i]>=0 && labels[i]==old && depths[i].a>.5 && oldDepth.a>.5) {
        ivec2 projected;
        if (reproject(position,depthOf(depths[i],u_depthRange),rowData(rows[i]).yzw,size,projected,expected,tolerance) &&
            all(equal(projected,q)) && abs(depthOf(oldDepth,u_oldDepthRange)-expected)<=tolerance) favored=old;
      }
    }
  }
  int best=0,fresh=0;
  float score=-1.,freshScore=-1.;
  for (int i=0;i<4;i++) {
    float adjacent=dot(vec4(equal(neighbors,ivec4(labels[i]))),vec4(1.));
    float base=float(votes[i])+u_spatial*adjacent+(labels[i]==center?.20:0.);
    if (base>freshScore) {freshScore=base;fresh=i;}
    float cost=base+(labels[i]==favored?u_temporal:0.);
    if (cost>score) {score=cost;best=i;}
  }
  if (labels[best]==center) { decision.g=1./255.; return; }
  owner=ids[best]; depth=depths[best];
  decision.rg=vec2(float(best+1),labels[best]!=labels[fresh] ? 3. : 2.)/255.;
  decision.a=float(max(0,labels[best]))/255.;
}
`,wg=`#version 300 es
precision highp float;
precision highp int;
uniform highp sampler2D u_decision,u_color,u_aux,u_tapColor,u_tapAux;
uniform bool u_high;
layout(location=0) out vec4 color;
layout(location=1) out vec4 aux;
void main() {
  ivec2 p=ivec2(gl_FragCoord.xy);
  ivec2 native=u_high?p/2:p;
  int tap=int(round(texelFetch(u_decision,native,0).r*255.))-1;
  if (tap<0) {
    color=texelFetch(u_color,p,0); aux=texelFetch(u_aux,p,0);
  } else {
    ivec2 q=native*2+ivec2(tap&1,tap>>1);
    color=texelFetch(u_tapColor,q,0); aux=texelFetch(u_tapAux,q,0);
  }
}
`;function Xp(e,{api:t,kit:r,target:a,table:i,program:n,textureUnit:s,fullscreen:o,maxSize:l,resources:f}){let c=a(2),d=a(3),u=a(2),m,g=[a(3),a(3)],p=n(_g),v=n(wg),x=i(512,8,l),b=f.texture(),y=["untouched","ambiguous","spatial","temporal","decisive"],_,A=0,w,k,T,R,h,E,F,B;function z(S,I){return(R!==S.renderMetadata||h!==I.key||E!==S.count)&&(T=t.memberships(S,I),w=new Float32Array(S.count*4),k=[new Float32Array(S.count*3),new Float32Array(S.count*3)],R=S.renderMetadata,h=I.key,E=S.count,_=void 0),T.selected.some(Boolean)}function M(S,I,D,L,P,j,U,O,{cut:q,locks:W,capture:Y,highColor:K}){let{w:ae,h:te,camera:pe}=L,oe=Xn.resets(_,L,P,q)??(_.output!==L.output?"view":null),$=oe?pe:_.camera,ne=r.splatFrames.create(D,O,r.M),G=1-A,J=k[G],X=k[A],{data:re}=D;for(let xe=0,ye=0,Te=0;xe<E;xe++,ye+=4,Te+=3){w[ye]=T.groups[xe];let Fe=xe*16,Re=Math.round(re[Fe+11])&15;if(Re&&Re!==1&&Re!==4&&Re!==7)J.set(ne(xe).position(),Te);else for(let Oe=0;Oe<3;Oe++)J[Te+Oe]=re[Fe+Oe];for(let Oe=0;Oe<3;Oe++)w[ye+1+Oe]=oe?0:X[Te+Oe]-J[Te+Oe]}x.upload(w);let V=!!W?.size;if(V){B?.length!==ae*te*4?B=new Uint8Array(ae*te*4):B.fill(0);for(let[xe,ye]of W.values())B[((te-1-ye)*ae+xe)*4]=255;s(10,b),e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,ae,te,0,e.RGBA,e.UNSIGNED_BYTE,B)}else s(10,I.textures[0]);let Z=g[G],H=oe?I:g[A],Q=K??c;Z.resize(ae,te),u.resize(ae,te),K&&(m??(m=a(2)),m.resize(ae*2,te*2)),s(1,I.textures[0]),s(2,I.textures[2]),s(3,d.textures[0]),s(4,d.textures[2]),s(5,H.textures[0]),s(6,H.textures[2]),e.disable(e.BLEND),e.disable(e.DEPTH_TEST);let Se=e.isEnabled(e.DITHER);e.disable(e.DITHER),o(p,Z.framebuffer,ae,te,{u_native:1,u_depth:2,u_taps:3,u_tapDepth:4,u_past:5,u_pastDepth:6,u_rows:8,u_locks:10,u_hasLocks:V,u_count:E,u_region:j,u_history:!oe,u_inverseView:U,u_oldView:$.view,u_oldProjection:$.projection,u_camera:[pe.tangent,pe.aspect,+pe.ortho,$.tangent],u_oldClip:[$.clipNear,$.clipFar],u_depthRange:pe.depthRange,u_oldDepthRange:$.depthRange,u_temporal:P.temporal,u_spatial:P.spatial,u_depthPixels:P.depthPixels,u_maxMotion:P.maxMotion}),s(1,Z.textures[1]),s(4,Q.textures[0]),s(5,Q.textures[1]);let ge=(xe,ye,Te)=>{s(2,ye.textures[0]),s(3,ye.textures[1]),o(v,xe.framebuffer,xe.width,xe.height,{u_decision:1,u_color:2,u_aux:3,u_tapColor:4,u_tapAux:5,u_high:Te})};if(ge(u,S,!1),K&&ge(m,K,!0),Se&&e.enable(e.DITHER),_={...L,key:P.key},A=G,Y){F?.length!==ae*te*4&&(F=new Uint8Array(ae*te*4)),e.bindFramebuffer(e.READ_FRAMEBUFFER,Z.framebuffer),e.readBuffer(e.COLOR_ATTACHMENT1),e.readPixels(0,0,ae,te,e.RGBA,e.UNSIGNED_BYTE,F);let xe=Object.fromEntries(y.map(Re=>[Re,0])),ye=new Uint8Array(ae*te),Te=new Uint8Array(ae*te),Fe=new Uint8Array(ae*te);for(let Re=0;Re<ye.length;Re++){let Oe=((te-1-Math.floor(Re/ae))*ae+Re%ae)*4;xe[y[ye[Re]=F[Oe+1]]]++,Te[Re]=F[Oe+2],Fe[Re]=F[Oe+3]}Y({w:ae,h:te,reset:oe,counts:xe,mask:ye,nativeFeature:Te,resolvedFeature:Fe})}return{geometry:K?m:u,contours:u,owner:Z}}return{sampleColor:c,sampleOwner:d,prepare:z,resolve:M,clear(){_=void 0}}}function kg(e,t,r){if(!t)return null;let{ramps:a}=t;if(!a||Object.getPrototypeOf(a)!==Object.prototype)throw new TypeError("Coverage voting needs a ramps object keyed by material");let{objectIds:i,materialIds:n,materials:s}=e.renderMetadata??{};if(!i||!n||!s||!e.count)return null;if(e.count>16777214)throw new RangeError("Coverage voting needs 24-bit splat IDs");let o=new Map,l=[];for(let[d,u]of Object.entries(a)){let m=s.indexOf(d);if(!Array.isArray(u)||!u.length||u.length>r||Array.from(u).some(g=>!Number.isInteger(g)||g<0||g>=r))throw new RangeError("Each coverage ramp needs valid scene palette indices");m<0||(o.set(m,l.length+1),l.push(u))}let f=new Map,c=new Float32Array(e.count*2);for(let d=0;d<e.count;d++){let u=n[d],m=o.get(u)??0,g=i[d]+"/"+u;f.has(g)||f.set(g,f.size+1),c[d*2]=f.get(g),c[d*2+1]=m}return l.length?{memberships:c,swatches:l}:null}var Tg=e=>`#version 300 es
precision highp float;
precision highp int;
uniform highp sampler2D u_base,u_sampleColor,u_sampleOwner,u_voteRows,u_voteRamps;
uniform vec3 u_votePalette[${e}],u_voteOutput[${e}];
out vec4 color;
vec2 identity(vec4 sampleRow) {
  vec3 bytes = round(sampleRow.rgb*255.0);
  int row = int(dot(bytes,vec3(1,256,65536)))-1;
  if (row<0) return vec2(0);
  vec4 packedRow=texelFetch(u_voteRows,ivec2((row>>1)&511,row>>10),0);
  return (row&1)==0?packedRow.rg:packedRow.ba;
}
void main() {
  ivec2 p=ivec2(gl_FragCoord.xy);
  color=texelFetch(u_base,p,0);
  vec2 ids[4];
  vec4 samples[4];
  for(int i=0;i<4;i++){
    ivec2 tap=p*2+ivec2(i&1,i>>1);
    vec4 owner=texelFetch(u_sampleOwner,tap,0);
    ids[i]=identity(owner);
    samples[i]=texelFetch(u_sampleColor,tap,0);
    if(ids[i].x>0.0) {
      float hi=owner.a;
      samples[i].a=dot(round(vec2(hi,samples[i].a)*255.0),vec2(256,1))/65535.0;
    }
  }
  if(ids[0].x==ids[1].x&&ids[0].x==ids[2].x&&ids[0].x==ids[3].x)return;
  int winner=0, bestCount=0;
  float bestDepth=2.0;
  for(int i=0;i<4;i++){
    int count=0;
    float depth=1.0;
    for(int j=0;j<4;j++)if(ids[i].x==ids[j].x){count++;depth=min(depth,samples[j].a);}
    if(count>bestCount||count==bestCount&&(depth<bestDepth||
        depth==bestDepth&&ids[i].x<ids[winner].x)){
      winner=i;bestCount=count;bestDepth=depth;
    }
  }
  int ramp=int(ids[winner].y)-1;
  if(ramp<0)return;
  vec3 mean=vec3(0);
  for(int i=0;i<4;i++)if(ids[i].x==ids[winner].x)mean+=samples[i].rgb;
  mean/=float(bestCount);
  float best=1.0e8;
  int bestIndex=0;
  for(int i=0;i<${e};i++){
    int index=int(texelFetch(u_voteRamps,ivec2(i,ramp),0).r)-1;
    if(index<0)break;
    vec3 difference=mean-u_votePalette[index];
    float error=dot(difference*difference,vec3(.30,.55,.15));
    if(error<best){best=error;bestIndex=index;}
  }
  color.rgb=u_voteOutput[bestIndex];
}
`;function Hp(e,{samples:t,source:r,resources:a,table:i,program:n,textureUnit:s,fullscreen:o,maxSize:l,paletteSize:f}){let c=i(512,12,l),d=a.texture(),u=n(Tg(f)),m,g,p,v,x;function b(y,_,A){if(m===y.renderMetadata&&g===_&&p===y.count&&x===A)return v;if(v=kg(y,_,A),m=y.renderMetadata,g=_,p=y.count,x=A,v){if(v.swatches.length>l)throw new RangeError("Coverage ramp table exceeds the device texture limit");c.upload(v.memberships);let w=new Float32Array(f*v.swatches.length);for(let[k,T]of v.swatches.entries())w.set(T.map(R=>R+1),k*f);s(13,d),e.texImage2D(e.TEXTURE_2D,0,e.R32F,f,v.swatches.length,0,e.RED,e.FLOAT,w)}return v}return{samples:t,source:r,prepare:b,finish(y,_,A,w,k){s(8,r.textures[0]),s(10,t.textures[0]),s(11,t.textures[1]),c.bind(),s(13,d),o(u,y,_,A,{u_base:8,u_sampleColor:10,u_sampleOwner:11,u_voteRows:12,u_voteRamps:13,u_votePalette:w,u_voteOutput:k??w})}}}var Zp=yr(Jp(),1),Qp=Zp.default??globalThis[Symbol.for("ink-studio.coverage-filter")],bu=31,eh=`
uniform bool u_filterMatte;
uniform highp sampler2D u_filterRows;
float filterSoftness(int row){
  return texelFetch(u_filterRows,ivec2((row>>2)&511,row>>11),0)[row&3];
}
`,Eg=`#version 300 es
precision highp float;
precision highp int;
uniform highp sampler2D u_center,u_taps,u_centerMatte,u_tapMatte;
uniform bool u_hasMatte;
out vec4 color;
void main(){
  ivec2 pixel=ivec2(gl_FragCoord.xy);
  vec4 center=texelFetch(u_center,pixel,0);
  float softness=u_hasMatte ? texelFetch(u_centerMatte,pixel,0).r : 1.;
  vec4 result=center;
  for(int i=0;i<4;i++){
    ivec2 tap=2*pixel+ivec2(i&1,i>>1);
    float weight=u_hasMatte ? min(softness,texelFetch(u_tapMatte,tap,0).r) : 1.;
    result+=.25*weight*(texelFetch(u_taps,tap,0)-center);
  }
  color=result;
}`;function th({target:e,table:t,maxSize:r,program:a,textureUnit:i,fullscreen:n}){let s=e(2),o=e(),l=a(Eg),f,c,d,u,m,g,p,v;return{taps:s,filtered:o,prepare(x,b,y,_,A){if(s.resize(y*2,_*2),o.resize(y,_),A&&(d??(d=e(3)),d.resize(y*2,_*2)),b.varied){f??(f=e(2)),c??(c=e(2)),f.resize(y,_),c.resize(y*2,_*2),u??(u=t(512,bu,r));let{materialIds:w,materials:k}=x.renderMetadata??{};if(g!==x.renderMetadata||p!==b||v!==x.count){m?.length!==x.count&&(m=new Float32Array(x.count));for(let T=0;T<x.count;T++)m[T]=b.at(k?.[w?.[T]]);u.upload(m),g=x.renderMetadata,p=b,v=x.count}}return{centerMatte:b.varied&&f,tapMatte:b.varied&&c,sampleDepth:A&&d,bindRows:()=>u?.bind()}},finish(x,b){i(1,x),i(2,s.textures[0]),i(5,b.centerMatte?b.centerMatte.textures[0]:x),i(6,b.tapMatte?b.tapMatte.textures[0]:x),n(l,o.framebuffer,o.width,o.height,{u_center:1,u_taps:2,u_centerMatte:5,u_tapMatte:6,u_hasMatte:!!b.centerMatte})}}}function rh(e,t,r,a,i){let n=new Uint8Array(r*a*4),s=new Float32Array(r*a);e.bindFramebuffer(e.READ_FRAMEBUFFER,t),e.readBuffer(e.COLOR_ATTACHMENT2),e.readPixels(0,0,r,a,e.RGBA,e.UNSIGNED_BYTE,n);let o=(i[1]-i[0])/16777215;for(let l=0;l<a;l++)for(let f=0;f<r;f++){let c=((a-1-l)*r+f)*4;s[l*r+f]=n[c+3]?i[0]+(n[c]+n[c+1]*256+n[c+2]*65536)*o:1/0}return s}function Li(e){return`
uniform highp sampler2D u_glassBoundary;
layout(location=${e?3:2}) out vec4 glassBack;
layout(location=${e?4:3}) out vec4 glassThrough;
void splitOpaqueSurface(vec4 color, float projectedDepth) {
  vec4 pane = texelFetch(u_glassBoundary, ivec2(gl_FragCoord.xy), 0);
  float boundary = dot(floor(pane.rgb * 255.0 + 0.5), vec3(1, 256, 65536)) / 16777215.0;
  bool behind = pane.a > 0.0 && projectedDepth > boundary + 0.0000001;
  glassBack = behind ? color : vec4(0);
  glassThrough = vec4(vec3(behind ? 1.0 : 0.0), 1.0);
}`}function ah(e,t,r,a){let i,n,s,o,l,f;function c(){i&&t.free(i),i=n=void 0,s=o=void 0}function d(g,p){let v=s*3,x=Math.floor(p.length/v);if(x&&e.texSubImage2D(e.TEXTURE_2D,0,0,g,s,x,e.RGB,e.FLOAT,p),x*v<p.length){let b=(p.length-x*v)/3;e.texSubImage2D(e.TEXTURE_2D,0,0,g+x,b,1,e.RGB,e.FLOAT,p,x*v)}}let u=()=>{e.activeTexture(e.TEXTURE0+r),e.bindTexture(e.TEXTURE_2D,i)};function m(g,p){if(!g){c();return}if(!p)return;let{count:v,degree:x,dc:b,sh:y,up:_,linear:A}=g;if(n!==g){let w=(x+1)**2-1;if(!Number.isInteger(x)||x<0||x>4||!Number.isInteger(v)||v<1||!(b instanceof Float32Array)||b.length!==v*3||!(y instanceof Float32Array)||y.length!==v*w*3||!["y","z"].includes(_)||A&&(!(A instanceof Uint8Array)||A.length!==v))throw new TypeError("Invalid live Gaussian harmonic rows");let k=Math.min(a,Math.max(1024,Math.ceil(v*(w+1+ +!!A/3)/(a-2)))),T=Math.ceil(v/k),R=T+Math.ceil(v*w/k),h=R+(A?Math.ceil(v/(3*k)):0);if(h>a)throw new RangeError("Gaussian harmonics exceed this device\u2019s WebGL texture size");if(e.activeTexture(e.TEXTURE0+r),i??(i=t.texture()),e.bindTexture(e.TEXTURE_2D,i),(k!==s||h!==o)&&(e.texImage2D(e.TEXTURE_2D,0,e.RGB32F,k,h,0,e.RGB,e.FLOAT,null),s=k,o=h),d(0,b),w&&d(T,y),A){let E=new Float32Array(Math.ceil(v/3)*3);E.set(A),d(R,E)}if(f=A?R*s:-1,e.getError()!==e.NO_ERROR)throw c(),new Error("Could not upload live Gaussian harmonics on this WebGL device");l=T*s,n=g}else u();return{u_gaussianSH:r,u_gaussianWidth:s,u_gaussianOffset:l,u_gaussianCount:v,u_gaussianColorOffset:f,u_gaussianZUp:_==="z"}}return{bind:m,rebind:u}}var Ag=[["z","1.0"],["(3.0*z*z-1.0)*0.5","3.0*z","3.0"],["(5.0*z*z-3.0)*z*0.5","(15.0*z*z-3.0)*0.5","15.0*z","15.0"],["((35.0*z*z-30.0)*z*z+3.0)*0.125","(35.0*z*z-15.0)*z*0.5","(105.0*z*z-15.0)*0.5","105.0*z","105.0"]],Rg=[["1.0","0.0"],["x","y"],["x*x-y*y","2.0*x*y"],["x*(x*x-3.0*y*y)","y*(3.0*x*x-y*y)"],["(x*x-y*y)*(x*x-y*y)-4.0*x*x*y*y","4.0*x*y*(x*x-y*y)"]];function fc(e){if(!Number.isInteger(e)||e<0||e>4)throw new RangeError("Invalid Gaussian SH degree");let t=(e+1)**2-1,r=[];for(let a=1;a<=e;a++)for(let i=-a;i<=a;i++){let n=Math.abs(i),s=(2*a+1)/(4*Math.PI)*(n?2:1);for(let c=a-n+1;c<=a+n;c++)s/=c;let l=((n%2?-1:1)*Math.sqrt(s)).toPrecision(16),f=a*a+a+i-1;r.push(`  color += gaussianCoefficient(first + ${f}) * (${l} * (${Ag[a-1][n]}) * (${Rg[n][+(i<0)]}));`)}return`
uniform highp sampler2D u_gaussianSH;
uniform int u_gaussianWidth, u_gaussianOffset, u_gaussianCount, u_gaussianColorOffset;
uniform bool u_gaussianZUp;
vec3 gaussianCoefficient(int offset) {
  return texelFetch(u_gaussianSH, ivec2(offset % u_gaussianWidth, offset / u_gaussianWidth), 0).rgb;
}
vec3 gaussianBase(int index) {
  return vec3(0.5) + 0.28209479177387814 * gaussianCoefficient(index);
}
vec3 gaussianRgb(int index, vec3 ray) {
  vec3 color = gaussianBase(index);
${e?`  vec3 d = normalize(u_gaussianZUp ? vec3(ray.x, -ray.z, ray.y) : ray);
  float x = d.x, y = d.y, z = d.z;
  int first = u_gaussianOffset + index * ${t};
${r.join(`
`)}`:""}
  color = clamp(color, 0.0, 1.0);
  if (u_gaussianColorOffset >= 0 && gaussianCoefficient(u_gaussianColorOffset + index / 3)[index % 3] > 0.5) {
    color = mix(1.055 * pow(color, vec3(1.0 / 2.4)) - 0.055, 12.92 * color, lessThanEqual(color, vec3(0.0031308)));
  }
  return color;
}
`}var sh=new WeakMap,Sg=512,nh=26,ih=27,Fg={replace:1,silhouette:2,depth:3,normals:4},zg=e=>Number.isInteger(e)&&e>=0&&e<=16777215,Mg=e=>[e>>16,e>>8&255,e&255].map(t=>t/255),dc=(e,t)=>e?.length===t&&Array.from(e).every(Number.isFinite),Pg=e=>Array.isArray(e)&&e.length>=2&&e.length<=8192&&Array.from(e).every(t=>dc(t,3));function ch(e,t){if(!e?.gaussianHarmonics||!Array.isArray(t)||!t.length||t.length>8)throw new TypeError("Gaussian part proxies need an imported live cloud and 1\u20138 parts");let{count:r,data:a}=e,i=new Float32Array(r),n=Array.from(t,(o,l)=>{let{mask:f,shape:c,mode:d="replace",color:u,light:m}=o??{},g=Fg[d];if(!Number.isInteger(g)||f?.count!==r||!f.indices?.length||!(Array.isArray(f.indices)||f.indices instanceof Uint32Array))throw new TypeError("A part proxy needs a nonempty painted mask and a valid mode");let p=new Set(f.indices);for(let T of f.indices){if(!Number.isInteger(T)||T<0||T>=r||i[T])throw new RangeError("Proxy masks must have unique, non-overlapping splat IDs");i[T]=g===1?-1:l+1+g*16}let v=f.indices[0];if(u!==void 0&&!zg(u)||m!==void 0&&(!dc(m.direction,3)||Math.hypot(...m.direction)<1e-6||!Number.isFinite(m.strength)||m.strength<0||m.strength>1))throw new TypeError("Proxy color or directional lighting is invalid");if(d==="normals"&&!m)throw new TypeError("A normals proxy needs a light");let x=m?[...m.direction,m.strength]:[0,1,0,0],b=c?.points;if(!Pg(b))throw new TypeError("A proxy needs finite XYZ points");let y=c.samples??b.map(()=>v);if(y.length!==b.length||Array.from(y).some(T=>!Number.isInteger(T)||T<0||T>=r||!p.has(T)))throw new RangeError("Each color sample must belong to its proxy mask");let _=[],A=T=>{let R=y[T],h=a[R*16+7];return[R,...u===void 0?[h&255,h>>8&255,h>>16].map(E=>E/255):Mg(u)]},w,k=0;if(c.type==="mesh"){let{triangles:T,normals:R}=c;if(b.length<3||!(Array.isArray(T)||T instanceof Uint32Array||T instanceof Uint16Array)||!T.length||T.length%3||T.length>98304||Array.from(T).some(h=>!Number.isInteger(h)||h<0||h>=b.length)||R!=null&&(!Array.isArray(R)||R.length!==b.length||Array.from(R).some(h=>!dc(h,3)||Math.hypot(...h)<1e-6)))throw new TypeError("A mesh proxy needs triangle indices and optional vertex normals");for(let h of T)_.push(...b[h],...R?.[h]??[0,0,0],...A(h));w=10}else if(c.type==="stroke"){let{radii:T}=c;if(k=c.minPixels??1,d==="normals"||m||!dc(T,b.length)||Array.from(T).some(R=>R<=0)||!Number.isFinite(k)||k<0||k>16)throw new TypeError("A stroke proxy needs positive radii and a minimum width from 0 to 16 art pixels");for(let R=0;R<b.length-1;R++)_.push(...b[R],T[R],...b[R+1],T[R+1],...A(R),...A(R+1));w=16}else throw new TypeError("Use a mesh or stroke for a part proxy");return{vertices:Float32Array.from(_),size:w,stroke:c.type==="stroke",role:g,owner:v,minPixels:k,live:u===void 0,light:x}}),s=Object.freeze({count:r,parts:n.length});return sh.set(s,{data:a,membership:i,entries:n,hasMetadata:n.some(o=>o.role!==1)}),s}function lh(e,t){if(!t)return null;let r=sh.get(t);if(r?.data!==e.data)throw new TypeError("Compile Gaussian part proxies for this imported world");return r}var uh=`
uniform highp sampler2D u_gaussianProxyRows;
uniform int u_gaussianProxyCount;
flat out int v_gaussianProxy;
`,fh=`
uniform highp sampler2DArray u_gaussianProxyLayers;
uniform vec2 u_proxyGrid;
uniform vec4 u_proxyLights[8];
uniform vec2 u_proxyDepthRange;
uniform mat4 u_proxyProjection;
flat in int v_gaussianProxy;
vec3 proxyNormal(vec2 encoded) {
  vec2 oct = (encoded*255.0-1.0)/127.0-1.0;
  vec3 n = vec3(oct, 1.0-abs(oct.x)-abs(oct.y));
  if (n.z < 0.0) n.xy = (1.0-abs(n.yx))*mix(vec2(-1),vec2(1),greaterThanEqual(n.xy,vec2(0)));
  return normalize(n);
}
float proxyLighting(vec3 n, vec4 light) {
  return mix(1.0, max(0.0, dot(n, normalize(light.xyz))), light.w);
}
`,oh=`
uniform mat4 u_view, u_proj;
uniform vec3 u_eye;
uniform bool u_ortho, u_live;
uniform vec4 u_clip, u_plane;
uniform vec2 u_viewport;
uniform float u_minRadius;
`,Cg=`
vec3 proxyColor(vec3 pos, vec4 source) {
  #ifdef SH
  vec3 ray = u_ortho ? -vec3(u_view[0].z,u_view[1].z,u_view[2].z) : pos-u_eye;
  if (u_live) return gaussianRgb(int(source.x),ray);
  #endif
  return source.yzw;
}
`;function Dg(e,t,r,a){let i=t===void 0?"":`#define SH
`+fc(t),n=e?`
layout(location=0) in vec4 a_start;
layout(location=1) in vec4 a_end;
layout(location=2) in vec4 a_colorA;
layout(location=3) in vec4 a_colorB;
flat out vec4 v_line, v_widthAndZ, v_axial;
flat out vec3 v_colorA,v_colorB,v_worldA,v_worldB;
`:`
layout(location=0) in vec3 a_position;
layout(location=1) in vec3 a_normal;
layout(location=2) in vec4 a_color;
out vec3 v_world,v_ink,v_normal;
out float v_z;
`,s=e?`
  vec3 a = a_start.xyz, b = a_end.xyz;
  vec4 av = u_view*vec4(a,1), bv = u_view*vec4(b,1);
  float da = -av.z-u_near, db = -bv.z-u_near;
  if (max(da,db) <= 0.0) { gl_Position=vec4(2,2,2,1); return; }
  float blendA = da < 0.0 ? da/(da-db) : 0.0;
  float blendB = db < 0.0 ? db/(db-da) : 0.0;
  vec4 ac = u_proj*mix(av,bv,blendA), bc = u_proj*mix(bv,av,blendB);
  vec2 ap = (ac.xy/ac.w*0.5+0.5)*u_viewport, bp = (bc.xy/bc.w*0.5+0.5)*u_viewport;
  float focal = u_proj[1][1]*u_viewport.y*0.5;
  vec2 rad = max(vec2(u_minRadius), focal*vec2(mix(a_start.w,a_end.w,blendA)/ac.w,
    mix(a_end.w,a_start.w,blendB)/bc.w));
  vec2 corner = vec2(gl_VertexID & 1,gl_VertexID >> 1);
  vec2 low = min(ap-rad.x,bp-rad.y), hi = max(ap+rad.x,bp+rad.y);
  gl_Position=vec4(mix(low,hi,corner)/u_viewport*2.0-1.0,0,1);
  v_line=vec4(ap,bp);
  v_widthAndZ=vec4(rad,ac.z/ac.w,bc.z/bc.w);
  v_axial=vec4(-mix(av,bv,blendA).z,-mix(bv,av,blendB).z,1.0/ac.w,1.0/bc.w);
  v_worldA=mix(a,b,blendA); v_worldB=mix(b,a,blendB);
  vec3 colorA=proxyColor(a,a_colorA), colorB=proxyColor(b,a_colorB);
  v_colorA=mix(colorA,colorB,blendA);v_colorB=mix(colorB,colorA,blendB);
`:`
  v_world=a_position; v_normal=a_normal; v_ink=proxyColor(a_position,a_color);
  vec4 view = u_view*vec4(a_position,1); v_z=-view.z;
  gl_Position=u_proj*view;
`,o=e?`
  vec2 axis=v_line.zw-v_line.xy, from=gl_FragCoord.xy-v_line.xy;
  float span=dot(axis,axis);
  float t=span<1e-8 ? float(v_widthAndZ.w<v_widthAndZ.z) : clamp(dot(from,axis)/span,0.0,1.0);
  if (length(from-axis*t)>mix(v_widthAndZ.x,v_widthAndZ.y,t)) discard;
  float w = t*v_axial.w/max(1e-8,mix(v_axial.z,v_axial.w,t));
  vec3 world=mix(v_worldA,v_worldB,w), ink=mix(v_colorA,v_colorB,w), normal=vec3(0,1,0);
  float z=mix(v_axial.x,v_axial.y,w);
  gl_FragDepth=mix(v_widthAndZ.z,v_widthAndZ.w,t)*0.5+0.5;
`:`
  vec3 world=v_world, ink=v_ink;
  vec3 normal=dot(v_normal,v_normal)>1e-8 ? normalize(v_normal) :
    normalize(cross(dFdx(v_world),dFdy(v_world)))*(gl_FrontFacing?1.0:-1.0);
  float z=v_z;
  gl_FragDepth=gl_FragCoord.z;
`;return[`#version 300 es
precision highp float;precision highp int;
${i}
${oh}
${n}
uniform float u_near;
${Cg}
void main(){${s}}`,`#version 300 es
precision highp float;precision highp int;
${oh}
${n.replace(/^layout.*\n/gm,"").replace(/\bout /g,"in ")}
uniform int u_pass, u_owner;
uniform vec4 u_range,u_light;
uniform vec3 u_fog;
layout(location=0) out vec4 color;
layout(location=1) out vec4 depth;
${r&&!a?"vec4 aux;":"layout(location=2) out vec4 aux;"}
${r?Li(a):""}
vec4 encode(int value) {
  return vec4(value&255,(value>>8)&255,(value>>16)&255,255)/255.0;
}
void main(){
  ${o}
  vec4 point=vec4(world,1);
  if (dot(point,u_plane)<0.0 || dot(u_view*point,u_clip)<0.0 || gl_FragDepth<0.0 || gl_FragDepth>1.0) discard;
  float linear=clamp((z-u_range.x)/(u_range.y-u_range.x),0.0,1.0);
  depth=vec4(linear,0,0,1); aux=vec4(0,0,0,1);
  if (u_pass==4) {
    normal/=dot(abs(normal),vec3(1));
    vec2 oct=normal.xy;
    if (normal.z<0.0) oct=(1.0-abs(oct.yx))*mix(vec2(-1),vec2(1),greaterThanEqual(oct,vec2(0)));
    float d=round(linear*65535.0);
    color=vec4(round((oct*0.5+0.5)*254.0)+1.0,floor(d/256.0),mod(d,256.0))/255.0;
  } else if (u_pass==1) {
    color=encode(u_owner+1); aux=encode(int(round(linear*16777215.0)));
  } else if (u_pass==2) {
    color=vec4(1);
  } else if (u_pass==3) {
    color=vec4(0);
  } else {
    ink*=mix(1.0,max(0.0,dot(normal,normalize(u_light.xyz))),u_light.w);
    float haze=u_range.z<1.0?smoothstep(u_range.z,1.0,linear)*u_range.w:0.0;
    color=vec4(mix(ink,u_fog,haze),1);
    ${r?"splitOpaqueSurface(color,gl_FragDepth);":""}
  }
}`]}function dh(e,t,r,a){let i=r(Sg,nh,a),n=new Map,s,o,l,f,c,d,u=[];function m(p){if(s===p){i.bind();return}for(let{vao:v,buffer:x}of u)t.free(v),t.free(x);u=p.entries.map(v=>{let x=t.allocate("VertexArray"),b=t.allocate("Buffer");e.bindVertexArray(x),e.bindBuffer(e.ARRAY_BUFFER,b),e.bufferData(e.ARRAY_BUFFER,v.vertices,e.STATIC_DRAW);let y=0;for(let[_,A]of(v.stroke?[4,4,4,4]:[3,3,4]).entries())e.enableVertexAttribArray(_),e.vertexAttribPointer(_,A,e.FLOAT,!1,v.size*4,y*4),v.stroke&&e.vertexAttribDivisor(_,1),y+=A;return{...v,vao:x,buffer:b}}),e.bindVertexArray(null),e.bindBuffer(e.ARRAY_BUFFER,null),i.upload(p.membership),s=p,o={u_gaussianProxyRows:nh,u_gaussianProxyLayers:ih,u_gaussianProxyCount:p.membership.length,u_proxyLights:Float32Array.from([...p.entries.flatMap(v=>v.light),...Array(8-p.entries.length).fill([0,1,0,0]).flat()])}}function g(p,v,x){let b=v.gaussian?.u_gaussianCount&&p.live&&x===0?v.degree:void 0,y=x===0&&v.glassLayers,_=(p.stroke?8:0)+(b??-1)+(y?v.wet?32:16:0);n.has(_)||n.set(_,t.program(...Dg(p.stroke,b,y,v.wet)));let A=n.get(_),{camera:w,width:k,height:T,scale:R,range:h,fog:E,plane:F,clip:B}=v;e.useProgram(A.p),e.bindVertexArray(p.vao),A.set({...v.gaussian,u_view:w.view,u_proj:w.projection,u_eye:w.eye,u_ortho:w.ortho,u_live:p.live,u_viewport:[k,T],u_near:w.clipNear,u_minRadius:p.minPixels/Math.SQRT2*R,u_range:h,u_fog:E,u_glassBoundary:13,u_light:p.light,u_pass:x,u_owner:p.owner,u_plane:F,u_clip:B});let z=p.vertices.length/p.size;p.stroke?e.drawArraysInstanced(e.TRIANGLE_STRIP,0,4,z):e.drawArrays(e.TRIANGLES,0,z)}return{prepare(p,v){m(p);let{width:x,height:b,camera:y}=v;e.activeTexture(e.TEXTURE0+ih),l?e.bindTexture(e.TEXTURE_2D_ARRAY,l):(l=t.allocate("Texture"),e.bindTexture(e.TEXTURE_2D_ARRAY,l),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MIN_FILTER,e.NEAREST),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MAG_FILTER,e.NEAREST));let _=p.hasMetadata?[x,b,u.length]:[1,1,1];if((!d||_.some((A,w)=>A!==d[w]))&&(e.texImage3D(e.TEXTURE_2D_ARRAY,0,e.RGBA8,..._,0,e.RGBA,e.UNSIGNED_BYTE,null),d=_),p.hasMetadata){f??(f=t.allocate("Framebuffer")),c??(c=t.allocate("Renderbuffer")),e.bindRenderbuffer(e.RENDERBUFFER,c),e.renderbufferStorage(e.RENDERBUFFER,e.DEPTH_COMPONENT16,x,b),e.bindFramebuffer(e.FRAMEBUFFER,f),e.framebufferRenderbuffer(e.FRAMEBUFFER,e.DEPTH_ATTACHMENT,e.RENDERBUFFER,c),e.viewport(0,0,x,b),e.disable(e.BLEND),e.enable(e.DEPTH_TEST),e.depthFunc(e.LEQUAL),e.depthMask(!0);for(let[A,w]of u.entries())w.role!==1&&(e.framebufferTextureLayer(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,l,0,A),e.clearBufferfv(e.DEPTH,0,[1]),e.clearBufferfv(e.COLOR,0,[0,0,0,0]),g(w,v,4));e.disable(e.DEPTH_TEST)}return{...o,u_proxyDepthRange:y.depthRange,u_proxyProjection:y.projection}},draw(p,v){for(let x of u)x.role===1&&g(x,p,v)},get hasGeometry(){return u.some(p=>p.role===1)}}}var Ih=yr(hh(),1);var bh=yr(vh(),1),xn=bh.default??globalThis[Symbol.for("ink-studio.camera-lens")];var yh=yr(xh(),1),_h=yh.default??globalThis[Symbol.for("ink-studio.camera-impulses")];var _u=new WeakMap;function Hn(e,t,r,a){if(!Number.isSafeInteger(r)||r<1||!Number.isSafeInteger(a)||a<1)throw new RangeError("Camera capture requires positive integer dimensions");let i=or(e,t,r,a),n=Object.freeze(Object.fromEntries(Object.entries(Or(i)).map(([o,l])=>[o,Object.freeze(l)]))),s=Object.freeze({pose:n,ortho:i.ortho,yaw:Math.atan2(n.back[0],n.back[2]),pitch:Math.asin(Math.max(-1,Math.min(1,n.back[1])))});return _u.set(s,{camera:i,height:a}),s}function wu(e,t,r,a){let i=Hn(e,t,r,a),{camera:n}=_u.get(i),{eye:s,back:o}=i.pose;return{snapshot:i,camera:{...i.pose,ortho:n.ortho,tangent:n.tangent,aspect:n.aspect,near:n.clipNear,far:n.clipFar,pixelHeight:a,observer:s.map((l,f)=>l-o[f]*n.setback)}}}function or(e,t,r,a){if(t.cameraSnapshot!==void 0){let w=_u.get(t.cameraSnapshot);if(!w)throw new TypeError("Use a camera snapshot from captureCamera");let{camera:k}=w,T=r/a,R=w.height/a;if(T===k.aspect&&R===1)return k;let h=k.projection.slice();return h[0]*=k.aspect/T,{...k,aspect:T,projection:h,footprint:k.footprint*R,shadowFootprint:k.shadowFootprint*R}}let i=t.cameraStaging??e.look?.cameraStaging,n=xn.frame(e,t,r,a,{orbit:i?.orbit,impulse:_h.frame}),{dist:s,distance:o,aspect:l,radius:f,ortho:c,tangent:d,clipNear:u,clipFar:m,setback:g}=n,p=xn.artView(n,a,e.look?.stable,t.stable),v=p===n.view?n.pose.eye:xn.fromView(p).eye,x=s*d,b=.4,y=1/d,_=c?new Float32Array([1/(x*l),0,0,0,0,1/x,0,0,0,0,-2/(m-b),0,0,0,-(m+b)/(m-b),1]):new Float32Array([y/l,0,0,0,0,y,0,0,0,0,(m+b)/(b-m),-1,0,0,2*m*b/(b-m),0]),A=c?o:s;return{view:Float32Array.from(p),projection:_,eye:v,aspect:l,ortho:c,radius:f,distance:o,lens:n.lens,composition:t.composition??n.base.composition??[.5,.5],setback:g,tangent:c?x:d,footprint:s*2*d/a,shadowFootprint:2*x/a,clipNear:u,clipFar:m,depthRange:[A-f,A+f],...n.motion&&{cameraImpulse:n.motion}}}function Or({eye:e,view:t}){return{eye:e.slice(),right:[t[0],t[4],t[8]],up:[t[1],t[5],t[9]],back:[t[2],t[6],t[10]]}}function kh(e,t,r=!1){let a=xn.pose(r?{...t,right:t.right.map(n=>-n)}:t),i=new Float32Array(xn.matrix(a));if(r)for(let n of[0,4,8,12])i[n]=-i[n];return{...e,eye:a.eye,view:i}}function wh(e,t,r){let a=e.asset.data,i=e.matrix,n=e.at,s=a[t],o=a[t+1],l=a[t+2],f=Math.fround;return f(r(f(i[0]*s+i[1]*o+i[2]*l+n[0]),f(i[3]*s+i[4]*o+i[5]*l+n[1]),f(i[6]*s+i[7]*o+i[8]*l+n[2])))}function Ig(e,t){let r=e.matrix,a=e.at,{sortLo:i,sortHi:n}=e.asset,s=t[2]*r[0]+t[6]*r[3]+t[10]*r[6],o=t[2]*r[1]+t[6]*r[4]+t[10]*r[7],l=t[2]*r[2]+t[6]*r[5]+t[10]*r[8],f=t[2]*a[0]+t[6]*a[1]+t[10]*a[2]+t[14],c=n.reduce((u,m,g)=>u+Math.max(Math.abs(m),Math.abs(i[g])),0),d=1e-6*(1+Math.abs(f)+Math.abs(a[0])+Math.abs(a[1])+Math.abs(a[2])+c*e.authored.scale);return[f+Math.min(s*i[0],s*n[0])+Math.min(o*i[1],o*n[1])+Math.min(l*i[2],l*n[2])-d,f+Math.max(s*i[0],s*n[0])+Math.max(o*i[1],o*n[1])+Math.max(l*i[2],l*n[2])+d]}function Th(){let e=new Uint32Array(65536),t,r,a;return function(n,s,o,l,f,c,d=[o,o],u=[0,0],m,g){let{count:p,data:v}=n,x=l?2:1,b=p+(l?.reduce((z,M)=>z+M.asset.count,0)??0);if(!t||t.length<b){let z=Math.max(b,Math.ceil((t?.length??0)*1.25));t=new Float32Array(z),r=new Uint16Array(z)}(!a||a.length<b*x)&&(a=new Int32Array(t.length*x));let y=s[2],_=s[6],A=s[10],w=s[14],k=m&&n.gaussianSort==="cameraDistance"?(z,M,S)=>-((z-m[0])**2+(M-m[1])**2+(S-m[2])**2):(z,M,S)=>y*z+_*M+A*S+w;for(let z=0,M=0;z<p;z++,M+=16)t[z]=k(v[M],v[M+1],v[M+2]);for(let z of n.moving??[]){if(z>=p)continue;let M=z*16,S=v[M+11]%16,I=v[M+12],D=v[M+13],L=v[M+14],P=v[M],j=v[M+1],U=v[M+2];if(S===2||S===3){let q=(S===2?d[Math.round(v[M+11])&8192?1:0]:o)*D/L+I,W=(q-Math.floor(q))*L;j+=S===2?-W:W,S===2&&(P+=u[0]*W/Math.max(D,1e-5),U+=u[1]*W/Math.max(D,1e-5))}else if(S===5){let O=o*D,q=Math.cos(O),W=Math.sin(O),Y=q*P+W*U;U=-W*P+q*U,P=Y}else j+=Math.sin(o*D+I)*L;t[z]=k(P,j,U)}let T=n.anim?.bones;if(T)for(let z of n.anim.boned??[]){if(z>=p)continue;let M=z*16,S=v[M],I=v[M+1],D=v[M+2],L=v[M+14],P=v[M+12]*12,j=v[M+13]*12,U=(q,W)=>T[q+W*3]*S+T[q+W*3+1]*I+T[q+W*3+2]*D+T[q+9+W],O=q=>{let W=U(P,q);return L>0?W+(U(j,q)-W)*L:W};t[z]=k(O(0),O(1),O(2))}let R=p;for(let z of l??[])for(let M=0;M<z.asset.data.length;M+=16)t[R++]=wh(z,M,k);let h=1/0,E=-1/0;for(let z=0;z<b;z++){let M=t[z];M<h&&(h=M),M>E&&(E=M)}if(f&&l.length<f.length){let z=0;for(let M of f){if(M===l[z]){z++;continue}let[S,I]=Ig(M,s);if(!(S>=h&&I<=E))for(let D=0;D<M.asset.data.length;D+=16){let L=wh(M,D,k);L<h&&(h=L),L>E&&(E=L)}}}for(let z of n.back??[])z<p&&(t[z]=h);if(c){let z=a.subarray(0,p);for(let M=0;M<p;M++)z[M]=M;return z.sort((M,S)=>t[M]-t[S]),c(z,t)}let F=65535/(E-h||1);e.fill(0);for(let z=0;z<b;z++)g&&g[z*16+3]<=0||e[r[z]=(t[z]-h)*F|0]++;let B=0;for(let z=0;z<e.length;z++){let M=e[z];e[z]=B,B+=M}if(l){for(let M=0;M<p;M++){let S=e[r[M]]++*2;a[S]=M,a[S+1]=0}let z=p;for(let M of l){let S=p+M.start,I=M.index+1;for(let D=0;D<M.asset.count;D++,z++){let L=e[r[z]]++*2;a[L]=S+D,a[L+1]=I}}}else for(let z=0;z<p;z++)g&&g[z*16+3]<=0||(a[e[r[z]]++]=z);return a.length===B*x?a:a.subarray(0,B*x)}}function sr(e){let t=new Map;function r(n){let s=e["create"+n]();if(!s)throw new Error("Could not allocate WebGL "+n);return t.set(s,()=>e["delete"+n](s)),s}function a(){let n=r("Texture");return e.bindTexture(e.TEXTURE_2D,n),e.texParameteri(e.TEXTURE_2D,e.TEXTURE_MIN_FILTER,e.NEAREST),e.texParameteri(e.TEXTURE_2D,e.TEXTURE_MAG_FILTER,e.NEAREST),e.texParameteri(e.TEXTURE_2D,e.TEXTURE_WRAP_S,e.CLAMP_TO_EDGE),e.texParameteri(e.TEXTURE_2D,e.TEXTURE_WRAP_T,e.CLAMP_TO_EDGE),n}function i(n,s,o){let l=e.createProgram();if(!l)throw new Error("Could not allocate WebGL program");let f=[];try{for(let[m,g]of[[e.VERTEX_SHADER,n],[e.FRAGMENT_SHADER,s]]){let p=e.createShader(m);if(!p)throw new Error("Could not allocate WebGL shader");if(f.push(p),e.shaderSource(p,g),e.compileShader(p),!e.getShaderParameter(p,e.COMPILE_STATUS))throw new Error("Ink Studio shader compilation failed: "+e.getShaderInfoLog(p));e.attachShader(l,p)}if(o&&e.transformFeedbackVaryings(l,o,e.INTERLEAVED_ATTRIBS),e.linkProgram(l),!e.getProgramParameter(l,e.LINK_STATUS))throw new Error("Ink Studio program linking failed: "+e.getProgramInfoLog(l));let c=Object.create(null),d=Object.create(null),u={[e.FLOAT]:"uniform1f",[e.INT]:"uniform1i",[e.SAMPLER_2D]:"uniform1i",[e.SAMPLER_3D]:"uniform1i",[e.SAMPLER_2D_ARRAY]:"uniform1i",[e.INT_SAMPLER_2D]:"uniform1i",[e.UNSIGNED_INT_SAMPLER_2D]:"uniform1i",[e.FLOAT_VEC2]:"uniform2fv",[e.FLOAT_VEC3]:"uniform3fv",[e.FLOAT_VEC4]:"uniform4fv",[e.BOOL]:"uniform1i",[e.BOOL_VEC2]:"uniform2iv",[e.BOOL_VEC3]:"uniform3iv",[e.BOOL_VEC4]:"uniform4iv",[e.INT_VEC2]:"uniform2iv",[e.INT_VEC3]:"uniform3iv",[e.INT_VEC4]:"uniform4iv",[e.UNSIGNED_INT]:"uniform1ui",[e.UNSIGNED_INT_VEC2]:"uniform2uiv",[e.UNSIGNED_INT_VEC3]:"uniform3uiv",[e.UNSIGNED_INT_VEC4]:"uniform4uiv",[e.FLOAT_MAT2]:"uniformMatrix2fv",[e.FLOAT_MAT3]:"uniformMatrix3fv",[e.FLOAT_MAT4]:"uniformMatrix4fv",[e.FLOAT_MAT2x3]:"uniformMatrix2x3fv",[e.FLOAT_MAT2x4]:"uniformMatrix2x4fv",[e.FLOAT_MAT3x2]:"uniformMatrix3x2fv",[e.FLOAT_MAT3x4]:"uniformMatrix3x4fv",[e.FLOAT_MAT4x2]:"uniformMatrix4x2fv",[e.FLOAT_MAT4x3]:"uniformMatrix4x3fv"};for(let m=0,g=e.getProgramParameter(l,e.ACTIVE_UNIFORMS);m<g;m++){let p=e.getActiveUniform(l,m),v=p.name.replace(/\[0\]$/,""),x=c[v]=e.getUniformLocation(l,v),b=u[p.type];p.size>1&&["uniform1f","uniform1i","uniform1ui"].includes(b)&&(b+="v"),b?.startsWith("uniformMatrix")?d[v]=y=>e[b](x,!1,y):b&&(d[v]=y=>e[b](x,y))}return t.set(l,()=>e.deleteProgram(l)),{p:l,u:c,set(m){for(let g of Object.keys(m))d[g]?.(m[g])}}}catch(c){throw e.deleteProgram(l),c}finally{for(let c of f)e.deleteShader(c)}}return{allocate:r,texture:a,program:i,free(n){t.get(n)?.(),t.delete(n)},dispose(){for(let n of[...t.values()].reverse())n();t.clear()}}}function Oi(e,t){let r=(n,s)=>{e.activeTexture(e.TEXTURE0+n),e.bindTexture(e.TEXTURE_2D,s)};function a(n=1,{integer:s=!1,floating:o=!1,depth:l=!1,halfColor:f=!1}={}){if(o&&!e.getExtension("EXT_color_buffer_float"))throw new Error("Spatial dither needs WebGL floating-point render attachments");let c=t.allocate("Framebuffer"),d=Array.from({length:n},()=>t.texture()),u=l?t.allocate("Renderbuffer"):null;e.bindFramebuffer(e.FRAMEBUFFER,c);let m=d.map((v,x)=>{let b=e.COLOR_ATTACHMENT0+x;return e.framebufferTexture2D(e.FRAMEBUFFER,b,e.TEXTURE_2D,v,0),b});e.drawBuffers(m),u&&(e.bindRenderbuffer(e.RENDERBUFFER,u),e.framebufferRenderbuffer(e.FRAMEBUFFER,e.DEPTH_ATTACHMENT,e.RENDERBUFFER,u)),e.bindFramebuffer(e.FRAMEBUFFER,null);let g=0,p=0;return{framebuffer:c,textures:d,get width(){return g},get height(){return p},dispose(){t.free(c);for(let v of d)t.free(v);u&&t.free(u)},ensureDepth(){u||(u=t.allocate("Renderbuffer"),e.bindRenderbuffer(e.RENDERBUFFER,u),g&&p&&e.renderbufferStorage(e.RENDERBUFFER,e.DEPTH_COMPONENT16,g,p),e.bindFramebuffer(e.FRAMEBUFFER,c),e.framebufferRenderbuffer(e.FRAMEBUFFER,e.DEPTH_ATTACHMENT,e.RENDERBUFFER,u))},resize(v,x){if(!(g===v&&p===x)){for(let[b,y]of d.entries())r(0,y),s?e.texImage2D(e.TEXTURE_2D,0,e.RGBA32I,v,x,0,e.RGBA_INTEGER,e.INT,null):f&&b===0?e.texImage2D(e.TEXTURE_2D,0,e.RGBA16F,v,x,0,e.RGBA,e.HALF_FLOAT,null):o?e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,v,x,0,e.RGBA,e.FLOAT,null):e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,v,x,0,e.RGBA,e.UNSIGNED_BYTE,null);if(u&&(e.bindRenderbuffer(e.RENDERBUFFER,u),e.renderbufferStorage(e.RENDERBUFFER,e.DEPTH_COMPONENT16,v,x)),e.bindFramebuffer(e.FRAMEBUFFER,c),e.checkFramebufferStatus(e.FRAMEBUFFER)!==e.FRAMEBUFFER_COMPLETE)throw new Error("Ink Studio could not build a complete WebGL render target");g=v,p=x}}}}function i(n,s,o){let l=t.texture(),f=n*4,c=new Float32Array(f),d=0;function u(m,g=m.length,p){let v=Math.max(1,Math.ceil(g/f));if(v>o)throw new RangeError("Ink Studio data exceeds the WebGL texture size limit");r(s,l),v!==d&&(e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,n,v,0,e.RGBA,e.FLOAT,null),d=v,p=void 0);let x=Math.floor(g/f),b=p===void 0&&x<v;if(p!==void 0){let y=p.length>1?[...p].sort((_,A)=>_-A):p;for(let _=0;_<y.length;){let A=y[_++];if(A>=x){b=A===x&&x<v;break}let w=A+1;for(;_<y.length&&y[_]<=w&&y[_]<x;)w=y[_++]+1;e.texSubImage2D(e.TEXTURE_2D,0,0,A,n,w-A,e.RGBA,e.FLOAT,m,A*f)}}else x&&e.texSubImage2D(e.TEXTURE_2D,0,0,0,n,x,e.RGBA,e.FLOAT,m);b&&(c.fill(0),c.set(m.subarray(x*f,g)),e.texSubImage2D(e.TEXTURE_2D,0,0,x,n,1,e.RGBA,e.FLOAT,c))}return{bind:(m=s)=>r(m,l),upload:u}}return{target:a,table:i,textureUnit:r}}var Ah=new WeakMap,Eh=new WeakMap,Rh=e=>Number.isFinite(e)&&e>=0&&e<=1,Bg=e=>Number.isInteger(e)&&e>=0&&e<=16777215,Lg=e=>[e>>16,e>>8&255,e&255].map(t=>t/255);function ku(e,t,r){if(e?.count!==t||!(Array.isArray(e.indices)||e.indices instanceof Uint32Array))throw new TypeError("A material needs a painted mask for this imported cloud");for(let a of e.indices){if(!Number.isInteger(a)||a<0||a>=t)throw new RangeError("Invalid painted material splat index");r(a)}}function Og(e,t){let{count:r,normals:a}=e,i=t.every(f=>Object.isFrozen(f)&&Object.isFrozen(f?.indices)),n=i?Eh.get(e):void 0;if(n?.masks.length===t.length&&t.every((f,c)=>f===n.masks[c]))return n;let s=new Float32Array(r*4),o=0;for(let[f,c]of t.entries())ku(c,r,d=>{let u=d*4;if(s[u+3])throw new RangeError("Material masks must contain unique, non-overlapping splat IDs");if(a)for(let m=0;m<3;m++)s[u+m]=a[d*3+m]/127;s[u+3]=f+1,o++});let l={masks:t,rows:s,assigned:o};return i&&Eh.set(e,l),l}function Sh(e,t){let r=e?.gaussianHarmonics,a=r?.count;if(!Number.isSafeInteger(a)||a<1||a!==e.count||!Array.isArray(t)||!t.length||t.length>6)throw new TypeError("Gaussian materials need an imported live cloud and 1\u20136 materials");let{normals:i}=r;if(i!==void 0&&(!(i instanceof Int8Array)||i.length!==a*3))throw new TypeError("Invalid imported material normal rows");let n=new Set,s=[],o=new Float32Array(144),l=new Float32Array(24),f=new Float32Array(24),c=Array.from(t,(g,p)=>{let{id:v,mask:x,ramp:b,captured:y=.65,detail:_=.2}=g??{},{ambient:A=.28,diffuse:w=.65,specular:k=.18,roughness:T=.6}=g?.lighting??{};if(typeof v!="string"||!v.trim()||n.has(v)||!Array.isArray(b)||!b.length||b.length>8||!Array.from(b).every(Bg)||![y,_,A,w,k,T].every(Rh))throw new TypeError("Materials need unique IDs, 1\u20138 ordered RGB swatches and response values from 0 to 1");return n.add(v),s.push(b.slice()),b.forEach((R,h)=>o.set(Lg(R),(p*8+h)*3)),l.set([A,w,k,T],p*4),f.set([b.length,y,_,0],p*4),x}),{rows:d,assigned:u}=Og(r,c),m=Object.freeze({count:a,assigned:u,materials:Object.freeze([...n])});return Ah.set(m,{harmonics:r,rows:d,assigned:u,ramp:o,response:l,settings:f,palettes:s,layers:n.size}),m}function ji(e,t){if(!t)return null;let r=Ah.get(t);if(!r||r.harmonics!==e.gaussianHarmonics||r.harmonics.count!==e.count)throw new TypeError("Compile Gaussian materials for this imported world");return r.assigned?r:null}function jg(e={}){let{direction:t=[-.65,.85,.55],strength:r=1}=e,a=t?.length===3&&Math.hypot(...t);if(!Number.isFinite(a)||a<1e-6||!Rh(r))throw new RangeError("Gaussian material light needs a finite direction and a strength from 0 to 1");return[...Array.from(t,i=>i/a),r]}var Fh=`
uniform vec3 u_gaussianMaterialRamp[48];
uniform vec4 u_gaussianMaterialSettings[6];
`,zh=`
${Fh}
uniform highp sampler2D u_gaussianMaterialRows;
uniform vec4 u_gaussianMaterialLight, u_gaussianMaterialResponse[6];
flat out int v_gaussianMaterial;

vec3 shadeGaussianMaterial(int index, vec3 ray, vec3 source) {
  vec4 row = texelFetch(u_gaussianMaterialRows, ivec2(index % 512, index / 512), 0);
  v_gaussianMaterial = int(row.w);
  if (v_gaussianMaterial == 0) return source;
  int slot = v_gaussianMaterial - 1;
  vec4 settings = u_gaussianMaterialSettings[slot], response = u_gaussianMaterialResponse[slot];
  float normalLength = length(row.xyz);
  float confidence = clamp(normalLength, 0.0, 1.0);
  vec3 normal = row.xyz / max(normalLength, 0.0001);
  vec3 light = u_gaussianMaterialLight.xyz;
  vec3 halfVector = light - ray / max(length(ray), 0.0001);
  float diffuse = abs(dot(normal, light));
  float sheen = pow(abs(dot(normal, halfVector / max(length(halfVector), 0.0001))), mix(48.0, 4.0, response.w));
  vec3 dc = clamp(gaussianBase(index), 0.0, 1.0);
  float detail = dot(dc, vec3(.30, .55, .15)) - .5;
  float tone = clamp(response.x + (response.y * diffuse + response.z * sheen) *
    u_gaussianMaterialLight.w * confidence + settings.z * detail, 0.0, 1.0);
  float stepAt = tone * (settings.x - 1.0);
  int lo = int(stepAt), hi = min(lo + 1, int(settings.x) - 1), start = slot * 8;
  vec3 base = mix(u_gaussianMaterialRamp[start + lo], u_gaussianMaterialRamp[start + hi], fract(stepAt));
  return clamp(base + settings.y * (source - dc), 0.0, 1.0);
}
`,Mh=`
flat in int v_gaussianMaterial;
uniform bool u_gaussianMaterialPass;
`,Ph=`
  if (u_gaussianMaterialPass) {
    vec3 slot = vec3(v_gaussianMaterial);
    o = vec4(vec3(equal(slot, vec3(1, 2, 3))) * a, a);
    od = vec4(vec3(equal(slot, vec3(4, 5, 6))) * a, a);
    return;
  }
`,Ng=`#version 300 es
precision highp float;
uniform sampler2D u_resolved, u_shaded, u_materialLow, u_materialHigh;
uniform int u_gaussianMaterialLayers;
${Fh}
out vec4 o;
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  o = texelFetch(u_resolved, p, 0);
  vec4 low = texelFetch(u_materialLow, p, 0);
  vec3 high = texelFetch(u_materialHigh, p, 0).rgb;
  float weight = 0.0;
  int slot = 0;
  for (int i = 0; i < u_gaussianMaterialLayers; i++) {
    float visible = i < 3 ? low[i] : high[i-3];
    if (visible > weight) { weight = visible; slot = i; }
  }
  if (weight < 0.035 || weight < 0.45 * low.a) return;
  vec3 source = texelFetch(u_shaded, p, 0).rgb;
  int start = slot * 8, count = int(u_gaussianMaterialSettings[slot].x);
  float best = 1e9;
  for (int i = 0; i < count; i++) {
    vec3 swatch = u_gaussianMaterialRamp[start + i];
    vec3 d = swatch - source;
    float error = dot(d * d, vec3(.30, .55, .15));
    if (error < best) { best = error; o.rgb = swatch; }
  }
}
`;function Ch(e,t,r){e.activeTexture(e.TEXTURE0+11);let a=t(512,11,r),i;return{bind(n,s){return n.rows!==i?(a.upload(n.rows),i=n.rows):a.bind(),{u_gaussianMaterialRows:11,u_gaussianMaterialLight:jg(s),u_gaussianMaterialRamp:n.ramp,u_gaussianMaterialSettings:n.settings,u_gaussianMaterialResponse:n.response}},rebind:a.bind}}function Dh({target:e,program:t,textureUnit:r,fullscreen:a}){let i=e(),n=e(2),s=t(Ng);return{source:i,coverage:n,resize(o,l){i.resize(o,l),n.resize(o,l)},finish(o,l,f,c,d){for(let[u,m]of[i.textures[0],l,...n.textures].entries())r(u+12,m);a(s,f,c,d,{u_resolved:12,u_shaded:13,u_materialLow:14,u_materialHigh:15,u_gaussianMaterialLayers:o.layers,u_gaussianMaterialRamp:o.ramp,u_gaussianMaterialSettings:o.settings})}}}var pc=Ih.default??globalThis[Symbol.for("ink-studio.png-bytes")],Tu=Symbol("Gaussian turntable coverage"),Eu=Symbol("Gaussian turntable normal owners");function Gg(e,t){let{angles:r,width:a,height:i,columns:n,fps:s,cutoff:o,pivot:l,normals:f}=t,c=(d,u,m)=>Number.isInteger(d)&&d>=u&&d<=m;if(!e?.gaussianHarmonics)throw new TypeError("A turntable needs a live imported Gaussian cloud");if(!Array.isArray(r)||!r.length||r.length>64||![...r].every(Number.isFinite)||!c(a,1,512)||!c(i,1,512)||!c(n,1,64)||!Number.isFinite(s)||s<1||s>60||!Number.isFinite(o)||o<=0||o>1||!Array.isArray(l)||l.length!==3||![...l].every(Number.isFinite)||typeof f!="boolean")throw new RangeError("A turntable needs 1\u201364 angles, valid tile dimensions, FPS, coverage cutoff and an XYZ pivot")}var Bh=e=>[e>>16,e>>8&255,e&255];function Ug(e,t){let[r,a,i]=Bh(t),n=0,s=1/0;for(let[o,[l,f,c]]of e.entries()){let d=.3*(r-l)**2+.55*(a-f)**2+.15*(i-c)**2;d<s&&(n=o,s=d)}return n}function qg(e,t,r,a,{right:i,up:n,back:s}){let o=a*3;if(o<0||!r||o+2>=r.length)return!1;let l=r[o],f=r[o+1],c=r[o+2],d=Math.hypot(l,f,c);if(!d)return!1;let u=p=>p[0]*l+p[1]*f+p[2]*c,m=u(s),g=(m<0?-.5:.5)/d;return e[t]=Math.round(255*(.5+g*u(i))),e[t+1]=Math.round(255*(.5+g*u(n))),e[t+2]=Math.round(255*(.5+g*m)),e[t+3]=255,!0}function Lh(e,t,r,{angles:a=Array.from({length:8},(u,m)=>m*45),width:i=128,height:n=i,columns:s=4,fps:o=8,cutoff:l=.25,pivot:f=r?.cam?.target??[0,0,0],frame:c={},normals:d=!1}={}){Gg(r,{angles:a,width:i,height:n,columns:s,fps:o,cutoff:l,pivot:f,normals:d});let u=Math.min(s,a.length),m=u*i,g=Math.ceil(a.length/u)*n;if(m*g>16e6)throw new RangeError("Turntable sheet exceeds the pixel budget");let p=c.splatPaint??r.splatPaint,v=ji(r,c.gaussianMaterials??r.gaussianMaterials),x=[...new Set([...r.pal,...p?.ramp??[],...v?.palettes.flat()??[]])];if(!x.length||x.length>255)throw new RangeError("A transparent turntable needs 1\u2013255 opaque palette entries");let b=x.map(Bh),y=b.length,_=new Map(x.map((S,I)=>[S,I])),A=new Uint8Array(m*g).fill(y),w=new Uint8Array(i*n*4),k=new Uint8Array(w.length),T=d?new Uint8Array(m*g*4):null,R=d?new Uint8Array(w.length):null,h=r.gaussianHarmonics.normals,E=[],F={x:i/2,y:n/2},B={...r.cam,...c.camera,pose:void 0,target:[...f],composition:[.5,.5],ortho:!0},z=sr(e);try{let I=function(D,L){e.bindFramebuffer(e.READ_FRAMEBUFFER,D),e.readPixels(0,0,i,n,e.RGBA,e.UNSIGNED_BYTE,L)};var M=I;let S=Oi(e,z).target();S.resize(i,n);for(let[D,L]of a.entries()){let P=L%360*Math.PI/180,j=Hn(r,{camera:{...B,yaw:P},cameraStaging:!1,cameraImpulses:!1,stable:!1},i,n),U=!1,O=!1;if(t(r,{...c,width:i,height:n,target:S,cameraSnapshot:j,gaussianColor:"palette",colored:!1,damp:!1,dither:c.dither??0,changedRows:[],splatPaint:p?{...p,preview:!1}:!1,[Tu]:te=>{I(te,k),U=!0},...d&&{[Eu]:{cutoff:Math.max(.035,l*.3),read:te=>{I(te,R),O=!0}}}}),!U||d&&!O)throw new Error("Turntable did not receive its Gaussian capture passes");if(I(S.framebuffer,w),e.getError()!==e.NO_ERROR)throw new Error("Could not read the rendered turntable frame");let q=D%u*i,W=Math.floor(D/u)*n,Y=0,K=0,ae=!1;for(let te=0;te<n;te++)for(let pe=0;pe<i;pe++){let oe=((n-1-te)*i+pe)*4;if(k[oe+3]<Math.ceil(l*255))continue;let $=w[oe]<<16|w[oe+1]<<8|w[oe+2];_.has($)||_.set($,Ug(b,$));let ne=(W+te)*m+q+pe;if(A[ne]=_.get($),T&&R[oe+3]){let G=(R[oe]|R[oe+1]<<8|R[oe+2]<<16)-1;qg(T,ne*4,h,G,j.pose)&&K++}Y++,ae||(ae=pe===0||te===0||pe===i-1||te===n-1)}E.push({angle:L,rect:{x:q,y:W,width:i,height:n},pivot:{...F},duration:1/o,pixels:Y,touchesBorder:ae,...d&&{normalPixels:K}})}}finally{e.bindFramebuffer(e.FRAMEBUFFER,null),z.dispose()}return{width:m,height:g,indices:A,...T&&{normal:T},metadata:{version:1,width:m,height:g,fps:o,cutoff:l,transparent:y,palette:[...b,[0,0,0]],projection:"orthographic",worldPivot:[...f],camera:{pitchDegrees:(B.pitch??0)*180/Math.PI,distance:B.dist},frames:E,...d&&{normalSpace:"view",encodings:{normal:"XYZ mapped from [-1,1] to RGB, alpha marks a normal"}}}}}async function Oh({width:e,height:t,indices:r,metadata:a}){let{palette:i,transparent:n}=a??{};if(!Number.isSafeInteger(e)||e<1||!Number.isSafeInteger(t)||t<1||!(r instanceof Uint8Array)||!Array.isArray(i)||i.length>256||!Number.isInteger(n)||n<0||n>=i.length||![...i].every(d=>Array.isArray(d)&&d.length===3&&[...d].every(u=>Number.isInteger(u)&&u>=0&&u<=255))||r.some(d=>d>=i.length))throw new TypeError("Expected a valid indexed turntable sheet");let s=pc.scanlines(e,t,r),o=new Blob([s]).stream().pipeThrough(new CompressionStream("deflate")),l=new Uint8Array(await new Response(o).arrayBuffer()),f=Uint8Array.from(i.flat()),c=new Uint8Array(i.length).fill(255);return c[n]=0,new Blob(pc.indexed(e,t,f,c,l),{type:"image/png"})}async function jh({width:e,height:t,normal:r}){if(!Number.isSafeInteger(e)||e<1||!Number.isSafeInteger(t)||t<1||!(r instanceof Uint8Array)||r.length!==e*t*4)throw new TypeError("Expected turntable normal map pixels");let a=new Blob([pc.scanlines(e,t,r,4)]).stream().pipeThrough(new CompressionStream("deflate")),i=new Uint8Array(await new Response(a).arrayBuffer());return new Blob(pc.rgba(e,t,i),{type:"image/png"})}function Nh(e,t){if(!t||!e.gaussianHarmonics)return null;let{mask:r,protect:a=!1,preview:i=!1,ramp:n}=t;if(!r||r.count!==e.gaussianHarmonics.count||!(Array.isArray(r.indices)||r.indices instanceof Uint32Array)||typeof a!="boolean"||typeof i!="boolean"||n!=null&&(!Array.isArray(n)||!n.length||n.length>64||!n.every(s=>Number.isInteger(s)&&s>=0&&s<=16777215)))throw new TypeError("Splat paint needs a mask for the imported cloud and an optional RGB ramp");return r.indices.length&&(a||i||n)?{mask:r,protect:a,preview:i,ramp:n}:null}var Wg=`#version 300 es
precision highp float;
uniform sampler2D u_resolved, u_sceneColor, u_coverage, u_marked;
uniform vec3 u_ramp[64];
uniform int u_rampCount;
uniform bool u_protect, u_preview;
out vec4 o;
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  vec4 base = texelFetch(u_resolved, p, 0);
  float marked = texelFetch(u_marked, p, 0).r, coverage = texelFetch(u_coverage, p, 0).a;
  if (marked >= 0.035 && marked >= 0.45 * coverage) {
    if (u_rampCount > 0) {
      vec3 source = texelFetch(u_sceneColor, p, 0).rgb;
      float best = 1e9;
      for (int i = 0; i < u_rampCount; i++) {
        vec3 d = u_ramp[i] - source;
        float error = dot(d*d, vec3(0.30, 0.55, 0.15));
        if (error < best) { best = error; base.rgb = u_ramp[i]; }
      }
    }
    if (u_protect) base.a = 0.5;
    if (u_preview) base.rgb = mix(base.rgb, vec3(.16, .92, .83), .53);
  }
  o = base;
}
`;function Gh({table:e,target:t,maxSize:r,program:a,textureUnit:i,fullscreen:n}){let s=t(),o=t(2),l=a(Wg),f=12,c=e(512,f,r),d;return{source:s,mask:o,resize(u,m){s.resize(u,m),o.resize(u,m)},bind(u){if(u!==d){let m=new Float32Array(u.count);for(let g of u.indices){if(!Number.isInteger(g)||g<0||g>=u.count)throw new RangeError("Invalid painted splat index");m[g]=1}c.upload(m),d=u}else c.bind();return f},finish(u,m,g,p,v){for(let[b,y]of[s.textures[0],m,...o.textures].entries())i(b+12,y);let x=new Float32Array(192);u.ramp?.forEach((b,y)=>x.set([b>>16,b>>8&255,b&255].map(_=>_/255),y*3)),n(l,g,p,v,{u_resolved:12,u_sceneColor:13,u_coverage:14,u_marked:15,u_rampCount:u.ramp?.length??0,u_ramp:x,u_protect:u.protect,u_preview:u.preview})}}}var Au=(e,t,r)=>Number.isSafeInteger(e)&&e>=t&&e<=r;function Uh(e,t={}){if(e===void 0||e==="center")return null;if(e!=="surface"||!t||typeof t!="object"||Array.isArray(t)||Object.keys(t).some(s=>!["region","layers","maxSplats","maxPixels"].includes(s)))throw new TypeError("Splat order needs center or surface with optional surface-order settings");let{region:r=[0,0,1,1],layers:a=4,maxSplats:i=8192,maxPixels:n=98304}=t;if(!Array.isArray(r)||r.length!==4||!Array.from(r).every(s=>Number.isFinite(s)&&s>=0&&s<=1)||!r[2]||!r[3]||r[0]+r[2]>1||r[1]+r[3]>1||!Au(a,2,8)||!Au(i,2,32767)||!Au(n,1,524288))throw new RangeError("Surface order needs a normalized region, 2\u20138 layers and bounded splat and pixel budgets");return{region:r,layers:a,maxSplats:i,maxPixels:n}}function qh(e,t,r){let[a,i,n,s]=e,o=Math.floor(t*a),l=Math.ceil(t*(a+n)),f=r-Math.ceil(r*(i+s)),c=r-Math.floor(r*i);return[o,f,l-o,c-f]}function Vg(e){let t=e.renderMetadata?.normals,r=e.surfaceData,a=e.pix,i=e.gaussianHarmonics?.normals,n=new Float32Array(e.count*4),s=!1;for(let o=0;o<e.count;o++){let l=o*3,f=o*8,c=o*4,d=t?.[l]??0,u=t?.[l+1]??0,m=t?.[l+2]??0;a?.[f]&&(d=a[f+3],u=a[f+4],m=a[f+5]),!d&&!u&&!m&&r?.[f]&&(d=r[f+1],u=r[f+2],m=r[f+3]),!(!d&&!u&&!m&&i&&(d=i[l]/127,u=i[l+1]/127,m=i[l+2]/127,d*d+u*u+m*m<.0225))&&Number.isFinite(d)&&Number.isFinite(u)&&Number.isFinite(m)&&(d||u||m)&&(n[c]=d,n[c+1]=u,n[c+2]=m,s=!0)}if(!s)return null;for(let o of e.back??[])o>=0&&o<e.count&&(n[o*4+3]=1);return n}var Wh=`
uniform bool u_surfacePeel;
uniform highp sampler2D u_surfaceRows;
flat out vec4 v_surfacePlane;
flat out vec2 v_surfaceAxial;
flat out uint v_surfaceRank;
void surfaceOrderVertex(int row, mat3 frame, mat3 view, mat3 cov, vec3 center, bool behind) {
  vec4 data = texelFetch(u_surfaceRows, ivec2(row % 512, row / 512), 0);
  vec3 normal = data.xyz;
  v_surfacePlane = vec4(0.0);
  if (dot(normal, normal) > 0.0 && abs(determinant(frame)) > 1e-8) {
    normal = normalize(view * transpose(inverse(frame)) * normal);
    v_surfacePlane = vec4(normal, dot(normal, center));
  }
  v_surfaceAxial = vec2(-center.z, 3.0 * sqrt(max(0.0, cov[0][0] + cov[1][1] + cov[2][2])));
  // Signed only here. A background row is behind every ordinary sample.
  if (data.w > 0.0 || behind) v_surfaceAxial.x = -v_surfaceAxial.x;
  v_surfaceRank = uint(gl_InstanceID) + 1u;
}`,Vh=`
uvec2 surfaceKey(vec4 rgba) {
  uvec4 bytes = uvec4(round(rgba * 255.0));
  return uvec2(bytes.r | (bytes.g << 8), bytes.b | (bytes.a << 8));
}
`,$h=`
uniform bool u_surfacePeel, u_surfaceNext, u_surfaceOrtho;
uniform highp sampler2D u_surfacePrevious;
uniform vec4 u_surfaceProjection;
uniform vec3 u_surfaceLens;
uniform vec2 u_surfaceRange;
uniform float u_surfaceNear;
flat in vec4 v_surfacePlane;
flat in vec2 v_surfaceAxial;
flat in uint v_surfaceRank;
${Vh}
vec4 surfacePeelKey(out float axial) {
  axial = abs(v_surfaceAxial.x);
  vec2 pixel = (gl_FragCoord.xy - u_surfaceLens.xy * 0.5) / u_surfaceLens.z;
  vec3 origin = u_surfaceOrtho ? vec3(pixel, 0.0) : vec3(0.0);
  vec3 ray = u_surfaceOrtho ? vec3(0.0, 0.0, -1.0) : vec3(pixel, -1.0);
  float facing = dot(v_surfacePlane.xyz, ray);
  if (abs(facing) >= .025 * length(ray)) {
    float hit = (v_surfacePlane.w - dot(v_surfacePlane.xyz, origin)) / facing;
    if (hit > 0.0) axial += clamp(hit - axial, -v_surfaceAxial.y, v_surfaceAxial.y);
  }
  axial = max(u_surfaceNear, axial);
  float projected = dot(u_surfaceProjection.xy, vec2(axial, 1.0))
    / dot(u_surfaceProjection.zw, vec2(axial, 1.0));
  uint depth = v_surfaceAxial.x < 0.0 ? 65535u : uint(round(clamp(projected * .5 + .5, 0.0, 1.0) * 65534.0));
  uint rank = v_surfaceRank;
  if (u_surfaceNext) {
    uvec2 previous = surfaceKey(texelFetch(u_surfacePrevious, ivec2(gl_FragCoord.xy), 0));
    uint last = previous.y & 32767u;
    if (last == 0u || depth < previous.x || (depth == previous.x && rank >= last)) discard;
    // An inversion relative to the submitted order is the only reason to
    // replace center compositing. Store the marker in the spare rank bit.
    if (rank > last) rank |= 32768u;
  }
  gl_FragDepth = float(depth) / 65535.0;
  return vec4(depth & 255u, depth >> 8, rank & 255u, rank >> 8) / 255.0;
}
`,$g=`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_color, u_depth, u_key;
layout(location=0) out vec4 color;
layout(location=1) out vec4 depth;
layout(location=2) out vec4 inverted;
${Vh}
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  uvec2 key = surfaceKey(texelFetch(u_key, p, 0));
  color = texelFetch(u_color, p, 0);
  depth = texelFetch(u_depth, p, 0);
  inverted = (key.y & 32768u) != 0u ? vec4(1.0) : vec4(0.0);
}`,Kg=`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_centerColor, u_centerDepth, u_orderedColor, u_orderedDepth, u_inverted, u_overflow;
uniform bool u_checkOverflow;
uniform ivec4 u_region;
uniform vec4 u_background;
layout(location=0) out vec4 color;
layout(location=1) out vec4 depth;
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  bool inBounds = all(greaterThanEqual(p, u_region.xy)) && all(lessThan(p, u_region.xy + u_region.zw));
  if (inBounds && texelFetch(u_inverted, p, 0).r > .5 &&
      (!u_checkOverflow || texelFetch(u_overflow, p, 0).a == 0.0 && texelFetch(u_overflow, p, 0).b == 0.0)) {
    vec4 c = texelFetch(u_orderedColor, p, 0), d = texelFetch(u_orderedDepth, p, 0);
    color = c + vec4(u_background.rgb, u_background.a) * (1.0 - c.a);
    depth = d + vec4(1.0, 0.0, 0.0, 1.0) * (1.0 - d.a);
  } else {
    color = texelFetch(u_centerColor, p, 0);
    depth = texelFetch(u_centerDepth, p, 0);
  }
}
`;function Kh(e,{target:t,table:r,maxSize:a,textureUnit:i,fullscreen:n,program:s}){e.activeTexture(e.TEXTURE0+3);let o=r(512,3,a),l=[],f,c,d,u,m,g,p=[0,0,0,0];function v(b){let y=[b.renderMetadata?.normals,b.pix,b.surfaceData,b.gaussianHarmonics?.normals,b.back,b.count];if(!f||y.some((_,A)=>_!==f[A])){let _=Vg(b);_&&o.upload(_),c=!!_,f=y}return c&&(o.bind(),o.bind(15)),c}function x(b,y,_,A,w,k){let{width:T,height:R}=b,{rect:h,layers:E,overflow:F}=A;e.activeTexture(e.TEXTURE0+1),d??(d=[t(3,{depth:!0}),t(3,{depth:!0})]),u??(u=t(3)),m??(m=s($g)),g??(g=s(Kg));let B=l[w]??(l[w]=t(2));for(let I of[...d,u,B])I.resize(T,R);let z=y.projection,M={u_surfacePeel:!0,u_surfaceRows:3,u_surfacePrevious:15,u_surfaceProjection:[-z[10],z[14],-z[11],z[15]],u_surfaceLens:[T,R,R/(2*y.tangent)],u_surfaceRange:y.depthRange,u_surfaceOrtho:y.ortho,u_surfaceNear:y.clipNear},S;try{e.enable(e.SCISSOR_TEST),e.scissor(...h),e.bindFramebuffer(e.FRAMEBUFFER,u.framebuffer);for(let I=0;I<3;I++)e.clearBufferfv(e.COLOR,I,p);for(let I=0,D=E+Number(F);I<D;I++){let L=d[I&1],P=d[I&1^1];e.bindFramebuffer(e.FRAMEBUFFER,L.framebuffer),e.viewport(0,0,T,R),e.disable(e.BLEND),e.enable(e.DEPTH_TEST),e.depthMask(!0),e.depthFunc(e.LEQUAL);for(let j=0;j<3;j++)e.clearBufferfv(e.COLOR,j,p);if(e.clearBufferfv(e.DEPTH,0,[1]),o.bind(),i(15,P.textures[2]),k({...M,u_surfaceNext:I>0}),S=L.textures[2],I===E)break;e.disable(e.DEPTH_TEST),e.enable(e.BLEND),e.blendFunc(e.ONE_MINUS_DST_ALPHA,e.ONE),i(1,L.textures[0]),i(2,L.textures[1]),i(5,L.textures[2]),n(m,u.framebuffer,T,R,{u_color:1,u_depth:2,u_key:5})}}finally{e.disable(e.SCISSOR_TEST),e.disable(e.DEPTH_TEST),e.disable(e.BLEND),e.depthMask(!0)}return i(1,b.textures[0]),i(2,b.textures[1]),i(5,u.textures[0]),i(6,u.textures[1]),i(9,u.textures[2]),i(13,S),n(g,B.framebuffer,T,R,{u_centerColor:1,u_centerDepth:2,u_orderedColor:5,u_orderedDepth:6,u_inverted:9,u_overflow:13,u_checkOverflow:F,u_region:h,u_background:_}),B}return{prepare:v,draw:x,uniforms:{u_surfaceRows:3,u_surfacePrevious:15}}}function Xh(e=8192){let t,r,a=0,i=[],n=[];return function(o,l,f,c){if(!(o instanceof Float32Array)||!Number.isSafeInteger(l)||l<0||l>o.length||!Array.isArray(f)||f.some(v=>!(v instanceof Float32Array)))throw new TypeError("Attached data needs bounded Float32 tables");let d=Math.ceil(l/e),u=f.map(v=>{let x=d;return d+=Math.ceil(v.length/e),x}),m=!t||t.length!==d*e||a!==l;m&&(t=new Float32Array(d*e));let g=new Set(c??[]),p=m||c===void 0||r!==o;if(p)t.set(o.subarray(0,l));else for(let v of c){let x=v*e,b=Math.min(l,x+e);x<b&&t.set(o.subarray(x,b),x)}return f.forEach((v,x)=>{if(m||i[x]!==v||n[x]!==u[x]){let b=u[x]*e;if(t.fill(0,b,b+Math.ceil(v.length/e)*e),t.set(v,b),!p)for(let y=u[x];y<u[x]+Math.ceil(v.length/e);y++)g.add(y)}}),r=o,a=l,i=f.slice(),n=u,{data:t,offsets:u,changedRows:p?void 0:[...g]}}}var Xg=new Float32Array(8);function Hh(e,t,r){let a=t.map(l=>l.brushwork?null:l.screenPrint?e.print.pack(l.screenPrint):e.maps(l).data),i=[...new Set(a.filter(Boolean))],n=new Float32Array(t.length*9*4),s=r+Math.ceil(n.length/8192),o=new Map;for(let l of i)o.set(l,s),s+=Math.ceil(l.length/8192);return t.forEach((l,f)=>{let c=l.brushwork,d=a[f],u=c||l.screenPrint?Xg:e.maps(l).levels[2].means;n.set([c?0:o.get(d)*(l.screenPrint?-1:1),c?l.seed&16777215:l.screenPrint?+(l.screenPrint.space==="screen"):l.resolution,c?l.seed>>>24:["plane","cylinder","sphere","triplanar"].indexOf(l.projection),["normal","luminance","hybrid"].indexOf(l.tone),l.scale,l.density,l.contrast,l.bias,...l.ink,l.strength,...l.paper,l.ambient,...l.origin,l.radius,...l.along,c?c.groupScale:l.lodBias,...c?[c.width,...c.detailPixels]:l.across,c?.groupContrast??0,...u],f*36)}),{params:n,fields:i}}function Yh(e){let t=Xh(),r,a,i,n,s,o,l;return(f,c,d,u)=>{let m=e.validate(f),g=f.splatFootprints?.frames;if(m!==r||g!==a||f.count!==i){if(e.validate(f),!g)throw new Error("Engraving needs retained surface axes");if(!(r&&m.indices===r.indices&&m.anchors===r.anchors&&m.restFrames===r.restFrames&&a===g&&i===f.count)){n=new Float32Array(f.count*16);for(let x=0;x<m.indices.length;x++){let b=m.indices[x];if(!b)continue;let y=x*6,_=x*16,A=x*3;n.set([b,...m.anchors.subarray(A,A+3),...m.restFrames.subarray(y,y+3),g[y],...m.restFrames.subarray(y+3,y+6),g[y+1],g[y+2],g[y+3],g[y+4],g[y+5]],_)}}(l!==m.styles||i!==f.count)&&({params:s,fields:o}=Hh(e,m.styles,2*Math.ceil(f.count*16/8192))),r=m,a=g,i=f.count,l=m.styles}let p=t(c,f.count*16,[n,s,...o],d);return{...p,uniforms:{u_engravingRows:p.offsets[0],u_engravingSettings:p.offsets[1],u_engravingLight:e.light(u)}}}}function Jh(e,t,r,a){let i=t(2048,14,r),n=new WeakMap,s=[];return(o,l,f,c)=>{if(f.engraving===!1)return;let d=[],u=new Map,m=c?e.validate(o):null;function g(y){if(!y)return 0;let _=JSON.stringify(y),A=u.get(_);if(A)return A;if(d.length>=64)throw new RangeError("Surface engraving exceeds 64 styles per view");return d.push(y),A=d.length,u.set(_,A),A}let p=new Set;if(m)for(let y=0;y<o.count;y++){let _=m.indices[y];_&&a.isRow(o.data,y*16)&&p.add(_)}let v=m?m.styles.map((y,_)=>p.has(_+1)?g(y):0):void 0,x=new WeakMap;for(let y of l)for(let _ of y?.surfaceCharts??[]){let A=_.engraving??(y.sceneMeshId?o.look?.engraving:void 0),w=A&&(typeof A=="object"&&n.get(A)||e.prepare(A));w&&typeof A=="object"&&n.set(A,w),x.set(_,g(w))}if(!d.length)return;let b=[...u.keys()];if(b.some((y,_)=>y!==s[_])||b.length!==s.length){let{params:y,fields:_}=Hh(e,d,0),A=[y,..._].reduce((T,R)=>T+Math.ceil(R.length/8192)*8192,0);if(A/8192>r)throw new RangeError("Surface engraving exceeds the GPU map budget");let w=new Float32Array(A),k=0;for(let T of[y,..._])w.set(T,k),k+=Math.ceil(T.length/8192)*8192;i.upload(w),s=b}return{key:JSON.stringify(b),bind:()=>i.bind(),mesh:y=>x.get(y)??0,curve:y=>v?.[(m?.indices[y]??0)-1]??0,uniforms:{u_engravingTex:14,u_engravingSettings:0,u_engravingLight:e.light(f.engravingLight??[-.45,.8,.55]),u_screenPrintOn:f.screenPrint!==!1,u_brushworkOn:f.brushwork!==!1}}}}var Hg=["screen","world","object","view"],Yg={dither:"screen",spacing:1,origin:[0,0,0]},Jg=e=>[...e.origin,e.spacing,Hg.indexOf(e.dither),0,0,0];function Zh(e,t,r){let a=t(256,27,r),i=t(2048,25,r),n,s,o,l,f;return(c,d,u,m)=>{let g=d??{...Yg,rules:[]},p=[g,...g.rules],v=JSON.stringify(p.map(h=>[h.dither,h.spacing,h.origin,h.object,h.material]));v!==l?(f=Float32Array.from(p.flatMap(Jg)),a.upload(f),l=v):a.bind();let x=(h,E)=>p.indexOf(e.matching(g,h,E))+1,b=c.renderMetadata,y=c.reconstructionPose?.base??(c.anim?.base instanceof Float32Array?c.anim.base:c.rest??c.data),_=c.engraving,A=c.splatFootprints?.frames,w=[c,c.count,b,v,y,_,A];if(!o||w.some((h,E)=>h!==o[E])||y===c.data&&u?.length!==0){(!n||n.length!==c.count*16)&&(n=new Float32Array(c.count*16)),s=new Uint8Array(c.count);for(let h=0;h<c.count;h++){let E=h*16,F=h*3,B=h*6,z=x(b?.objects?.[b.objectIds?.[h]],b?.materials?.[b.materialIds?.[h]]);s[h]=z;let M=_?.indices[h]>0,S=M?_.anchors.subarray(F,F+3):y.subarray(E,E+3),I=b?.normals?.subarray(F,F+3)??[0,0,0],D=M&&_.restFrames.subarray(B,B+6),L=M&&A?.subarray(B,B+6);n.set([...S,z,...D||[0,0,0,0,0,0],...L||[...I,0,0,0]],E)}i.upload(n),o=w}else i.bind();let T=e.viewProjection(m),R=[[1,0,0],[0,1,0],[0,0,1]].map(h=>T(...h));return{select:x,slot:h=>s[h]??1,key:v,bindRules:()=>a.bind(),bindSites:()=>i.bind(),uniforms:{u_markRules:27,u_markSites:25,u_markViewX:R.map(h=>h[0]),u_markViewY:R.map(h=>h[1])}}}}var Qh=`
uniform bool u_markPass;
uniform highp sampler2D u_markSites;
flat out vec4 v_markWorld,v_markRest;
flat out vec3 v_markWorldX,v_markWorldY,v_markRestX,v_markRestY;
`,e0=`
if(u_markPass){
  ivec2 q=ivec2((a_index&511)*4,a_index>>9);
  vec4 a=texelFetch(u_markSites,q,0),b=texelFetch(u_markSites,q+ivec2(1,0),0);
  vec4 c=texelFetch(u_markSites,q+ivec2(2,0),0),d=texelFetch(u_markSites,q+ivec2(3,0),0);
  vec3 referenceU=b.xyz,referenceV=vec3(b.w,c.xy);
  vec3 liveU=vec3(c.zw,d.x),liveV=d.yzw;
  if(dot(referenceU,referenceU)<1e-14){
    vec3 n=liveU;
    if(dot(n,n)<1e-14) n=transpose(mat3(u_view))*vec3(0.,0.,1.);
    n=normalize(n);
    referenceU=normalize(cross(abs(n.x)<.8?vec3(1.,0.,0.):vec3(0.,1.,0.),n));
    referenceV=cross(n,referenceU);
    liveU=referenceU;liveV=referenceV;
  }
  vec3 u=FM*liveU*sc,v=FM*liveV*sc;
  vec2 pu=(T*u).xy,pv=(T*v).xy;
  float det=pu.x*pv.y-pu.y*pv.x;
  v_markWorld=vec4(pos,a.w);v_markRest=vec4(a.xyz,1.);
  v_markWorldX=vec3(0);v_markWorldY=vec3(0);v_markRestX=vec3(0);v_markRestY=vec3(0);
  if(abs(det)>1e-9){
    v_markWorldX=(u*pv.y-v*pu.y)/det;v_markWorldY=(v*pu.x-u*pv.x)/det;
    v_markRestX=(referenceU*pv.y-referenceV*pu.y)/det;v_markRestY=(referenceV*pu.x-referenceU*pv.x)/det;
  }
}
`,t0=`
uniform bool u_markPass;
flat in vec4 v_markWorld,v_markRest;
flat in vec3 v_markWorldX,v_markWorldY,v_markRestX,v_markRestY;
`,r0=`
if(u_markPass){
  if(v_gl>0.5)discard;
  o=vec4(v_markWorld.xyz+v_markWorldX*v_d.x+v_markWorldY*v_d.y,v_markWorld.w);
  od=vec4(v_markRest.xyz+v_markRestX*v_d.x+v_markRestY*v_d.y,v_markRest.w);
  return;
}
`,a0=`
uniform highp sampler2D u_markWorld,u_markRest,u_markRules;
uniform vec3 u_markViewX,u_markViewY;
vec2 markView(vec3 p){return vec2(dot(p,u_markViewX),dot(p,u_markViewY));}
vec4 markRule(int slot,int offset){return texelFetch(u_markRules,ivec2(2*(slot-1)+offset,0),0);}
ivec2 markCoordinates(ivec2 pixel,ivec2 screen,vec4 explicitRule,int explicitMode,float scale){
  vec4 world=texelFetch(u_markWorld,pixel,0);
  int slot=int(world.w);
  if(slot<=0)return ivec2(floor(vec2(screen)/scale));
  int mode=explicitMode>=0 ? explicitMode : int(markRule(slot,1).x);
  if(mode==0)return ivec2(floor(vec2(screen)/scale));
  vec4 rule=explicitMode>=0 ? explicitRule : markRule(slot,0);
  vec3 point=(mode==2 ? texelFetch(u_markRest,pixel,0).xyz : world.xyz)-rule.xyz;
  float span=rule.w*scale;
  if(mode==3)return ivec2(floor(markView(point)/span+1e-5));
  ivec3 cell=ivec3(floor(point/span+1e-5));
  return ivec2(dot(vec3(cell),vec3(1,3,2)),dot(vec3(cell),vec3(2,1,3)));
}
ivec2 markCoordinates(ivec2 pixel,ivec2 screen){return markCoordinates(pixel,screen,vec4(0),-1,1.);}
vec3 markPoint(ivec2 pixel,int mode){
  return mode==2 ? texelFetch(u_markRest,pixel,0).xyz : texelFetch(u_markWorld,pixel,0).xyz;
}
float markFootprint(ivec2 pixel,ivec2 step,int slot,int mode,vec3 point){
  ivec2 size=textureSize(u_markWorld,0);
  for(int side=1;side>=-1;side-=2){
    ivec2 neighbor=pixel+step*side;
    if(any(lessThan(neighbor,ivec2(0)))||any(greaterThanEqual(neighbor,size)))continue;
    if(int(texelFetch(u_markWorld,neighbor,0).w)!=slot)continue;
    vec3 delta=markPoint(neighbor,mode)-point;
    return mode==3 ? length(markView(delta)) : length(delta);
  }
  return 0.;
}
float markGain(ivec2 pixel,vec4 rule,int mode,float scale,vec2 fade){
  if(fade.y<=0.)return 1.;
  int slot=int(texelFetch(u_markWorld,pixel,0).w);
  if(mode<0 && slot>0){ mode=int(markRule(slot,1).x); rule=markRule(slot,0); }
  float width=scale;
  if(mode>0&&slot>0){
    vec3 point=markPoint(pixel,mode);
    float footprint=max(markFootprint(pixel,ivec2(1,0),slot,mode,point),
      markFootprint(pixel,ivec2(0,1),slot,mode,point));
    if(footprint<=1e-7)return 1.;
    width=rule.w*scale/footprint;
  }
  if(fade.x==fade.y)return float(width>=fade.y);
  return smoothstep(fade.x,fade.y,width);
}
ivec2 positiveGrid(ivec2 p,ivec2 size){return (p%size+size)%size;}
`;function n0(e,t,r,a,i){let n=e.getParameter(e.ACTIVE_TEXTURE),s=e.getParameter(e.TEXTURE_BINDING_2D),o=a.table(1024,2,i),l=r.texture(),f=r.texture();e.activeTexture(n),e.bindTexture(e.TEXTURE_2D,s);let c,d,u;function m(){o.bind(),a.textureUnit(1,l),a.textureUnit(6,f)}let g=v=>{if(c!==v.splatFootprints||d!==v.count){let x=u;if(u=t.plan(v),p=u.styles.some(b=>b.depth==="plane"),u.width>i||u.height>i)throw new RangeError("Footprint atlas exceeds the texture limit");u.indices!==x?.indices?o.upload(u.indices):o.bind(),a.textureUnit(1,l),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,64,2,0,e.RGBA,e.FLOAT,u.params),a.textureUnit(6,f),u.atlas!==x?.atlas&&e.texImage2D(e.TEXTURE_2D,0,e.R32F,u.width,u.height,0,e.RED,e.FLOAT,u.atlas),c=v.splatFootprints,d=v.count}else o.bind();return a.textureUnit(1,l),a.textureUnit(6,f),{u_footprintRows:2,u_footprintParams:1,u_footprintAtlas:6,u_footprintColumns:u.columns}},p=!1;return Object.defineProperty(g,"hasPlanes",{get:()=>p}),g.rebind=m,g}function i0(e,{target:t,textureUnit:r,fullscreen:a,copy:i}){let n=t(),s,o,l,f,c,d;function u(g,p,v,x,b=0){e.bindFramebuffer(e.READ_FRAMEBUFFER,g.framebuffer),e.readBuffer(e.COLOR_ATTACHMENT0+b),e.readPixels(0,0,v,x,e.RGBA,e.UNSIGNED_BYTE,p)}function m(g,p,v,x,b,y,{source:_=n,depthRange:A}={}){let w=x*b;f?.length!==w&&(s=new Uint8Array(w*4),o=new Uint8Array(w*4),l=new Uint8Array(w*3),f=new Uint32Array(w),c=new Uint8Array(w)),u(_,s,x,b),u(g,o,x,b);for(let T=0;T<b;T++)for(let R=0;R<x;R++){let h=T*x+R,E=((b-1-T)*x+R)*4;f[h]=o[E]|o[E+1]<<8|o[E+2]<<16,l[3*h]=s[E],l[3*h+1]=s[E+1],l[3*h+2]=s[E+2]}if(p){p!==_&&u(p,o,x,b);let T=p===_?s:o;for(let R=0;R<b;R++)for(let h=0;h<x;h++)c[R*x+h]=+(T[((b-1-R)*x+h)*4+3]<192)}if(A){d?.length!==w&&(d=new Float32Array(w));let[T,R]=A;u(g,o,x,b,2);for(let h=0;h<b;h++)for(let E=0;E<x;E++){let F=((b-1-h)*x+E)*4,B=o[F]|o[F+1]<<8|o[F+2]<<16;d[h*x+E]=o[F+3]>127?T+(R-T)*B/16777215:1/0}}let k=y({w:x,h:b,rgb:l},{splatId:f,protected:p&&c,...A&&{depth:d}});if(r(8,_.textures[0]),k!==l){for(let T=0;T<b;T++)for(let R=0;R<x;R++){let h=(T*x+R)*3,E=((b-1-T)*x+R)*4;s[E]=k[h],s[E+1]=k[h+1],s[E+2]=k[h+2]}e.texSubImage2D(e.TEXTURE_2D,0,0,0,x,b,e.RGBA,e.UNSIGNED_BYTE,s)}a(i,v,x,b,{u_src:8})}return{buffer:n,finish:m}}function o0(e,{api:t,target:r,textureUnit:a,program:i,fullscreen:n}){let s=r(),o=i(`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_input;
uniform vec2 u_size, u_origin, u_rotation;
uniform float u_cellSize, u_aspect, u_gap;
uniform vec3 u_gapColor;
uniform int u_kind;
out vec4 color;
${t.glsl}
void main(){
  vec3 cell=inkGridCell(vec2(gl_FragCoord.x,u_size.y-gl_FragCoord.y),u_kind,u_cellSize,u_origin,u_rotation,u_aspect);
  ivec2 p=clamp(ivec2(floor(cell.xy)),ivec2(0),ivec2(u_size)-1);
  p.y=int(u_size.y)-1-p.y;
  color=cell.z<u_gap?vec4(u_gapColor,1.0):texelFetch(u_input,p,0);
}`);return function(f,c,d,u,m,g,p){t.dimensions(d,u,m),s.resize(u,m),p(f,c,u,m,s.framebuffer),g||(e.canvas.width!==u&&(e.canvas.width=u),e.canvas.height!==m&&(e.canvas.height=m)),e.disable(e.DEPTH_TEST),e.disable(e.CULL_FACE),e.disable(e.STENCIL_TEST),e.disable(e.SCISSOR_TEST),e.disable(e.BLEND),e.colorMask(!0,!0,!0,!0),a(0,s.textures[0]),n(o,g,u,m,{u_input:0,u_size:[u,m],u_origin:d.origin,u_rotation:[d.cos,d.sin],u_cellSize:d.size,u_aspect:d.aspect,u_gap:d.gap,u_gapColor:d.gapColor.map(v=>v/255),u_kind:d.kind}),e.activeTexture(e.TEXTURE0)}}var Zg=`#version 300 es
void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.0-1.0,0,1);}`,Qg=`#version 300 es
precision highp float;precision highp int;
uniform highp sampler2D u_matData,u_matSource,u_matBones,u_matBase;
uniform int u_matRows,u_matCount;uniform bool u_matHasBase,u_matOrtho,u_matLiveLight;
uniform vec3 u_matEye,u_matView,u_matLight;uniform float u_matTime;
out vec4 color;
vec4 setting(int id,int slot){int q=id*9+slot;return texelFetch(u_matData,ivec2(q%1024,u_matRows+q/1024),0);}
vec3 unit(vec3 a,vec3 fallback){float l=length(a);return l>1e-8?a/l:fallback;}
mat3 bone(int id,out vec3 translation){int i=id*3;ivec2 p=ivec2(i%768,i/768);vec4 a=texelFetch(u_matBones,p,0),b=texelFetch(u_matBones,p+ivec2(1,0),0),c=texelFetch(u_matBones,p+ivec2(2,0),0);translation=vec3(a.w,b.w,c.w);return transpose(mat3(a.xyz,b.xyz,c.xyz));}
float lobe(vec4 p,vec3 n,vec3 t,vec3 b,vec3 v,vec3 light,float visibility,float steps){
 vec3 h=unit(v+light,n);float nt=dot(n,h);if(dot(n,light)<=0.0||nt<=0.0)return 0.0;
 float ht=dot(t,h),hb=dot(b,h),c=cos(p.w),s=sin(p.w);
 float response=exp(-pow((ht*c+hb*s)/nt/max(.001,p.x),2.0))*exp(-pow((hb*c-ht*s)/nt/max(.001,p.y),2.0));
 float w=clamp(response*p.z*visibility,0.0,1.0);return steps>1.0?floor(w*steps+.5)/steps:w;
}
void main(){ivec2 pixel=ivec2(gl_FragCoord.xy);int i=pixel.x+pixel.y*512;
 vec4 previous=u_matHasBase?texelFetch(u_matBase,pixel,0):vec4(1,1,1,0);
 if(i>=u_matCount){color=vec4(0);return;}
 vec4 normal=texelFetch(u_matData,ivec2(pixel.x*2,pixel.y),0),axis=texelFetch(u_matData,ivec2(pixel.x*2+1,pixel.y),0);
 int id=int(normal.w)-1;ivec2 source=ivec2(pixel.x*4,pixel.y);
 vec4 at=texelFetch(u_matSource,source,0),shape=texelFetch(u_matSource,source+ivec2(2,0),0),animation=texelFetch(u_matSource,source+ivec2(3,0),0);
 int flags=int(shape.w),kind=flags&15;
 if(id<0||at.w<=0.0||(flags&(32768|32))!=0){color=previous;return;}
 vec3 position=at.xyz,n=normal.xyz,t=axis.xyz;mat3 transform=mat3(1);
 float ph=animation.x,sp=animation.y,rg=animation.z,ex=animation.w,time=u_matTime;
 if(kind==5){float a=time*sp,c=cos(a),s=sin(a);transform=mat3(c,0,-s,0,1,0,s,0,c);position=transform*position;}
 else if(kind==12||kind==13){vec3 move;transform=bone(int(ph+.5),move);vec3 p=transform*position+move;
  if(rg>0.0){vec3 move2;mat3 second=bone(int(sp+.5),move2);p=mix(p,second*position+move2,rg);transform=transform*(1.0-rg)+second*rg;}
  position=p;if(kind==13){position.x+=.022*sin(time*1.9+position.y*1.3+position.z*.9+1.0);position.y+=.0132*sin(time*2.47+position.x*1.1+1.0);}}
 else if(kind==6)position.y+=sin(time*sp+ph)*rg;
 else if(kind==8){float f=.2+.8*abs(sin(time*sp+ph));position.x=rg+(position.x-rg)*f;position.z=ex+(position.z-ex)*f;position.y+=.14*sin(time*sp*.31+ph);}
 else if(kind==9)position.xz*=1.0+rg*sin(time*sp+ph-position.y*ex);
 else if(kind==10){float q=length(position.xz),w=min(1.0,q*.22);position.y+=rg*w*sin(time*sp+ph-q*ex);position.xz+=rg*.6*w*vec2(-position.z,position.x)/max(q,.01)*sin(time*sp*.7+ph-q*ex*.6);}
 else if(kind==14){float spread=rg*max(0.0,position.y-ex);position.x+=spread*sin(time*sp+ph);position.z+=spread*.6*sin(time*sp*.73+ph*1.7);}
 else if(kind==2||kind==3||kind==15){float phase=fract(time*sp/max(rg,.000001)+ph);position.y+=(kind==3?1.0:-1.0)*phase*rg;
  if(kind==3)position.x+=sin(phase*7.0+ph*50.0)*.25*phase;
  if(kind==15){position.x+=sin(phase*11.0+ph*40.0)*ex;position.z+=cos(phase*7.0+ph*23.0)*ex*.6;}}
 else if(kind==11){position.x+=rg*sin(time*sp+position.y*1.3+position.z*.9+ph);position.y+=rg*.6*sin(time*sp*1.3+position.x*1.1+ph);}
 if(abs(determinant(transform))>1e-8)n=transpose(inverse(transform))*n;t=transform*t;
 n=unit(n,vec3(0,1,0));t-=n*dot(t,n);t=unit(t,unit(cross(abs(n.x)<.8?vec3(1,0,0):vec3(0,1,0),n),vec3(1,0,0)));
 vec3 b=cross(n,t),v=unit(u_matOrtho?u_matView:u_matEye-position,n),light=unit(u_matLiveLight?u_matLight:setting(id,8).xyz,vec3(0,1,0));
 float packed=texelFetch(u_matSource,source+ivec2(1,0),0).w;
 vec3 original=vec3(mod(packed,256.0),mod(floor(packed/256.0),256.0),floor(packed/65536.0))/255.0;
 vec3 rgb=min(vec3(1),original*(previous.w>0.0?previous.rgb:vec3(1)));
 vec4 diffuse=setting(id,0);rgb*=mix(vec3(1),diffuse.rgb,diffuse.a);
 vec4 sky=setting(id,3),horizon=setting(id,4),ground=setting(id,5);
 float nv=clamp(dot(n,v),0.0,1.0),up=n.y*2.0*nv-v.y,q=clamp(abs(up)/.8,0.0,1.0);q=q*q*(3.0-2.0*q);
 vec3 reflected=mix(horizon.rgb,up<0.0?ground.rgb:sky.rgb,q);
 float reflection=clamp((horizon.a+(1.0-horizon.a)*pow(1.0-nv,ground.a))*sky.a,0.0,1.0);
 rgb=mix(rgb,reflected,reflection);
 vec4 spec=setting(id,1),specColor=setting(id,2),coat=setting(id,6),coatColor=setting(id,7);
 rgb=mix(rgb,specColor.rgb,lobe(spec,n,t,b,v,light,axis.w,specColor.a));
 rgb=mix(rgb,coatColor.rgb,lobe(coat,n,t,b,v,light,axis.w,coatColor.a));
 color=vec4(rgb/max(original,vec3(.00001)),1);
}`;function s0(e,t,r,a,i){let n=i.KIT,s=i.MaterialControls??n?.material,o=i.SurfaceLook??n?.surface,l=S=>!!S.surfaces?.some(I=>I.settings?.materialControls);if(!s||!o)return{has:()=>!1,compose:(S,I,D,L,P)=>P};let f,c,d,u,m,g,p,v,x,b,y,_,A,w,k,T,R=[],h,E;function F(S,I){if(S===void 0)return I;if(Array.isArray(S))return S;let D=typeof S=="string"?parseInt(S.slice(1),16):f.pal[S];return[D>>>16&255,D>>8&255,D&255].map(L=>L/255)}function B(S){let{settings:I,light:D}=S,L=I.layers??{},P=["control-diffuse","control-reflection","control-specular","control-coating"],j=o.prepare({...I,layers:Object.fromEntries(P.map(K=>[K,L[K]]))},f.pal,D,f.surfaceEffects,{paletteRoles:f.paletteRoles}),U=K=>j.layers.find(ae=>ae.id===K),O=U(P[0]),q=U(P[1]),W=U(P[2]),Y=U(P[3]);if(j.layers.some(K=>K.mask||K.drive||K.spatialMask))throw new Error("Native material-control slots do not accept masks or signal drives; add them as separate surface layers");return[...F(O?.color,[1,1,1]),O?.strength??0,...W?.roughness??[.45,.45],W?.strength??0,W?.rotation??0,...F(W?.color,[1,1,1]),W?.steps??I.steps??0,...F(q?.sky,[.6,.78,.97]),q?.strength??0,...F(q?.horizon,[.86,.91,.97]),q?.f0??.04,...F(q?.ground,[.21,.23,.28]),q?.power??5,...Y?.roughness??[.12,.12],Y?.strength??0,Y?.rotation??0,...F(Y?.color,[1,1,1]),Y?.steps??I.steps??0,...D??[0,1,0],0]}function z(S,I){let D=I.materialRevision??S.materialRevision,L=f!==S||c!==S.data||d!==S.count||p?.length!==S.surfaces.length||u!==S.surfaceData||m!==S.surfaces||g!==D||p?.some((P,j)=>P!==S.surfaces[j].settings);if(L){f=S,c=S.data,d=S.count,u=S.surfaceData,m=S.surfaces,g=D,p=m.map(P=>P.settings),y=Math.ceil(S.count/512),v=new Float32Array((y+Math.ceil(m.length*9/1024))*4096),b=[],m.forEach((P,j)=>{P.settings?.materialControls&&v.set(B(P),y*4096+j*36)});for(let P=0;P<S.count;P++)m[u?.[P*8]-1]?.settings?.materialControls&&b.push(P);_??(_=r.table(1024,31,a))}if(L||S.anim?.rig||I.changedRows?.length!==0){let P=S.anim?.rig,j=S.rest??S.anim?.base??S.data,U=new Map;for(let O of b){let q=O*8,W=u[q]-1,Y=m[W].settings,K=[0,1,2].map($=>(j[O*16+$]-(Y.origin?.[$]??0))/(Y.scale??1)),ae=Array.from(u.subarray(q+1,q+4)),te=u[q+5]||u[q+6]||u[q+7]?Array.from(u.subarray(q+5,q+8)):Y.direction??[1,0,0],pe={x:[1,0,0],y:[0,1,0],z:[0,0,1]};if(typeof te=="string")te=pe[te]??pe.x;else if(typeof te=="function")te=te(K,ae);else if(te.type==="circular")te=n.V.cross(pe[te.axis]??pe.y,K);else if(te.type==="weave"){let $=pe[te.along]??(Array.isArray(te.along)?te.along:pe.x),ne=pe[te.across]??(Array.isArray(te.across)?te.across:pe.y),G=te.scale??.2;te=Math.floor(n.V.dot($,K)/G)+Math.floor(n.V.dot(ne,K)/G)&1?$:ne}else Array.isArray(te)||(te=pe.x);if(!Array.isArray(te)||te.length!==3||!te.every(Number.isFinite))throw new TypeError("Material direction must produce finite XYZ");let oe=P?.free?.[O]?0:P?.bid?.[O];if(oe){let $=U.get(oe);if(!$){let ne=P.M.subarray(oe*12,oe*12+9);$={A:ne,normal:Math.abs(n.M.det(ne))>1e-8?n.M.tr(n.M.inv(ne)):n.M.id()},U.set(oe,$)}ae=n.M.app($.normal,ae),te=n.M.app($.A,te)}v.set([...ae,W+1,...te,u[q+4]],q)}_.upload(v)}else _.bind()}function M(S,I,D,L,P){if(I.materialControls===!1||!S.count||!l(S))return P;if(!T&&!e.getExtension("EXT_color_buffer_float"))throw new Error("Native material controls require EXT_color_buffer_float");try{z(S,I)}catch(q){throw f=null,q}T??(T=t.program(Zg,Qg)),k??(k=t.allocate("VertexArray")),A??(A=t.texture()),w??(w=t.texture()),P||(r.textureUnit(21,w),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,1,1,0,e.RGBA,e.FLOAT,new Float32Array([1,1,1,0])));let j=[512,Math.ceil(S.count/512)];(R[0]!==j[0]||R[1]!==j[1])&&(r.textureUnit(31,A),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,...j,0,e.RGBA,e.FLOAT,null),R=j,_.bind());let U=x??(x=t.allocate("Framebuffer"));if(e.bindFramebuffer(e.FRAMEBUFFER,U),e.framebufferTexture2D(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,e.TEXTURE_2D,A,0),e.drawBuffers([e.COLOR_ATTACHMENT0]),e.checkFramebufferStatus(e.FRAMEBUFFER)!==e.FRAMEBUFFER_COMPLETE)throw new Error("Material finish framebuffer is incomplete");E!==S.surfaceLight&&(E=S.surfaceLight,h=E?o.prepareLightTrack(E):null);let O=I.materialLight??h?.(L);if(O&&(!Array.isArray(O)||O.length!==3||!O.every(Number.isFinite)||Math.hypot(...O)<1e-8))throw new TypeError("Material light needs a nonzero finite XYZ direction");return e.viewport(0,0,...R),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),e.disable(e.SCISSOR_TEST),e.colorMask(!0,!0,!0,!0),e.bindVertexArray(k),e.useProgram(T.p),T.set({u_matData:31,u_matSource:0,u_matBones:4,u_matBase:21,u_matRows:y,u_matCount:S.count,u_matHasBase:P,u_matEye:D.eye,u_matView:[D.view[2],D.view[6],D.view[10]],u_matOrtho:D.ortho,u_matTime:L,u_matLight:O??[0,1,0],u_matLiveLight:!!O}),e.drawArrays(e.TRIANGLES,0,3),e.bindFramebuffer(e.FRAMEBUFFER,null),r.textureUnit(21,A),!0}return{has:l,compose:M}}var c0=e=>e?.type==="diffuse";function l0(e,t,r,a,i,n,s,o){if(r.surface===!1||r.diffuseRamps===!1||!t.surfaceData||!t.surfaces?.length||!t.surfaces.some(({settings:A})=>Object.values(A.layers??{}).some(c0)))return null;let l=e.KIT,f=e.SurfaceLook??l?.surface;if(!f||!l?.splatFrames)throw new Error("Diffuse ramps need the Ink Studio KIT");let c=t.surfaceLight&&f.prepareLightTrack(t.surfaceLight)(i),d=f.lightRamps(r.raw?!1:r.surfaceLightRamps??t.look?.surfaceLightRamps),u=t.surfaces.map(({settings:A,light:w})=>{let k=f.withLightRamps(A,d),T=Object.entries(k.layers??{}).filter(([,h])=>c0(h));if(!T.length)return null;let R=f.prepare({...k,layers:Object.fromEntries(T),rainRipple:void 0,opacity:void 0},t.pal,c||w,t.surfaceEffects,{paletteRoles:t.paletteRoles,paletteConstraints:!1,facingColors:!1,directionalColors:!1,skipMasks:r.lookMasks===!1,paintShadowBands:r.shadowBandPaint!==!1,shadeNormals:r.shadeNormals!==!1});return R.diffuseLayers?R:null}),m=l.splatFrames.create(t,n,l.M),g=[a.view[2],a.view[6],a.view[10]],p=t.surfaceData,v=f.STRIDE,x=[0,0,0],b=[0,0,0,1,0],y,_;for(let A=0;A<t.count;A++){let w=A*v,k=A*16,T=u[p[w]-1];if(!T||s[k+3]<=0)continue;let R=m(A),h=R.position(),E=s[k+7],F=a.ortho?g:a.eye.map((S,I)=>S-h[I]),B=p.subarray(w+1,w+4),z=p.subarray(w+5,w+8),M={position:R.rest,worldPosition:h,normal:Array.from(B),tangent:z.some(Boolean)?Array.from(z):void 0,view:R.localOffset(...F),lightDirection:l.V.norm(R.localOffset(...T.sun)),shadeNormalFrame:R,shadeNormalLight:T.sun,shadowBandBias:r.shadowBandPaint===!1?0:t.renderMetadata?.inkControls?.[A*4],time:i,visibility:p[w+4]};x[0]=(E&255)/255,x[1]=(E>>>8&255)/255,x[2]=(E>>>16&255)/255,f.shade(T,M,x,b),y??(y=s.slice()),y[k+7]=Math.round(b[0]*255)+256*Math.round(b[1]*255)+65536*Math.round(b[2]*255),o&&(_??(_=t.pix.slice()),_[A*8]=0)}return y?{data:y,pixels:_}:null}var Ni=`
uniform highp sampler2D u_eData,u_eCookies;
uniform highp sampler3D u_eShadow;
uniform int u_eCount,u_eFogCount,u_ePick,u_eCutoutCount;
uniform vec3 u_eShadowMin,u_eShadowSize;
uniform float u_eShadowStep,u_eAmbient;
uniform vec4 u_eSun;
uniform vec3 u_eSunColor;
vec4 eRow(int light,int row){return texelFetch(u_eData,ivec2(light*11+row,0),0);}
vec3 eLinear(vec3 s){return mix(s/12.92,pow((s+.055)/1.055,vec3(2.4)),step(vec3(.04045),s));}
vec3 eSRGB(vec3 s){s=max(s,vec3(0));return mix(s*12.92,1.055*pow(s,vec3(1.0/2.4))-.055,step(vec3(.0031308),s));}
float eShadow(vec3 p,vec3 toLight,float stop,float bias){
  if(u_eShadowStep<=0.0)return 1.0;
  float t=max(bias,u_eShadowStep*.12);
  for(int k=0;k<40;k++){
    if(t>=stop-bias)return 1.0;
    vec3 uv=((p+toLight*t-u_eShadowMin)/u_eShadowStep+.5)/u_eShadowSize;
    if(any(lessThan(uv,vec3(0)))||any(greaterThan(uv,vec3(1)))){t+=u_eShadowStep;continue;}
    float d=texture(u_eShadow,uv).r;
    if(d<max(.0015,u_eShadowStep*.025))return 0.0;
    t+=max(u_eShadowStep*.12,d*.8);
  }
  return 1.0;
}
vec4 eCutoutRow(int i,int row){return texelFetch(u_eData,ivec2(i*6+row,1),0);}
bool eShellSlab(inout vec2 time,float p,float d,float low,float high){
  if(abs(d)<=1e-8)return p>=low&&p<=high;
  float a=(low-p)/d,b=(high-p)/d;
  time=vec2(max(time.x,min(a,b)),min(time.y,max(a,b)));
  return time.x<=time.y;
}
bool eShellHit(vec3 p,vec3 dir,float stop,vec2 depth,vec4 region,vec4 map,float cutoff){
  vec2 time=vec2(1e-5,stop);
  if(!eShellSlab(time,p.x,dir.x,0.0,1.0)||!eShellSlab(time,p.y,dir.y,0.0,1.0)||
     !eShellSlab(time,p.z,dir.z,depth.x,depth.y)||time.x>=stop)return false;
  vec2 base=map.xy+p.xy*map.zw,speed=dir.xy*map.zw;
  ivec2 stride=ivec2(sign(speed)*step(vec2(1e-8),abs(speed)));
  vec2 grid=base+speed*time.x;
  ivec2 size=ivec2(region.zw),cell=clamp(ivec2(
    stride.x<0?ceil(grid.x)-1.0:floor(grid.x),stride.y<0?ceil(grid.y)-1.0:floor(grid.y)),ivec2(0),size-1);
  int count=size.x+size.y+1;
  for(int k=0;k<count;k++){
    ivec2 next=cell+stride;
    float tx=stride.x!=0&&next.x>=0&&next.x<size.x?(float(cell.x+int(stride.x>0))-base.x)/speed.x:1e30;
    float ty=stride.y!=0&&next.y>=0&&next.y<size.y?(float(cell.y+int(stride.y>0))-base.y)/speed.y:1e30;
    float tail=min(time.y,min(tx,ty));
    vec4 texel=round(255.0*texelFetch(u_eCookies,ivec2(region.xy)+cell,0));
    if(tail>=time.x&&texel.a>=cutoff){
      ivec3 bytes=ivec3(texel.rgb);
      int packed=bytes.r+256*bytes.g+65536*bytes.b;
      float back=mix(depth.x,depth.y,float(packed>>12)/4095.0);
      float front=mix(depth.x,depth.y,float(packed&4095)/4095.0);
      vec2 cellTime=vec2(time.x,tail);
      if(eShellSlab(cellTime,p.z,dir.z,back,front)&&cellTime.x<stop)return true;
    }
    if(tail>=time.y)break;
    if(tx<=ty)cell.x=next.x;
    if(ty<=tx)cell.y=next.y;
    time.x=max(time.x,tail);
  }
  return false;
}
float eCutoutShadow(vec3 p,vec3 sampleAt,float endBias){
  if(u_eCutoutCount==0)return 1.0;
  vec3 ray=sampleAt-p;float stop=length(ray);
  if(stop<=endBias+1e-5)return 1.0;
  vec3 dir=ray/stop;
  for(int i=0;i<16;i++){
    if(i>=u_eCutoutCount)break;
    vec4 at=eCutoutRow(i,0),n=eCutoutRow(i,1),u=eCutoutRow(i,2),v=eCutoutRow(i,3);
    vec3 offset=at.xyz-p;
    float facing=dot(dir,n.xyz),axial=dot(offset,n.xyz);
    vec4 region=eCutoutRow(i,4),mapping=eCutoutRow(i,5);
    if(v.w>.5){
      vec3 o=vec3(-dot(offset,u.xyz),-dot(offset,v.xyz),axial);
      vec3 d=vec3(dot(dir,u.xyz),dot(dir,v.xyz),-facing);
      if(eShellHit(o,d,stop-endBias,vec2(n.w,u.w),region,mapping,at.w))return 0.0;
      continue;
    }
    if(abs(facing)<=1e-8)continue;
    float hit=axial/facing;if(hit<=1e-5||hit>=stop-endBias)continue;
    vec3 local=dir*hit-offset;
    vec2 uv=vec2(dot(local,u.xyz),dot(local,v.xyz));
    if(any(lessThan(uv,vec2(0)))||any(greaterThan(uv,vec2(1))))continue;
    ivec2 texel=ivec2(region.xy+clamp(floor(mapping.xy+uv*mapping.zw),vec2(0),region.zw-1.0));
    if(round(255.0*texelFetch(u_eCookies,texel,0).a)>=at.w)return 0.0;
  }
  return 1.0;
}
vec3 eCookie(int i,vec3 p){
  vec4 region=eRow(i,6);if(region.z<=0.0)return vec3(1);
  vec4 at=eRow(i,0),n=eRow(i,1),u=eRow(i,7),v=eRow(i,8),move=eRow(i,9);
  vec3 delta=at.xyz-p;float forward=-dot(delta,n.xyz);if(forward<=0.0)return vec3(0);
  vec2 uv=vec2(.5-dot(delta,u.xyz)/forward,.5-dot(delta,v.xyz)/forward);
  if(any(lessThan(uv,vec2(0)))||any(greaterThanEqual(uv,vec2(1))))return vec3(0);
  uv=(uv-.5)*move.zw+.5+move.xy;if(v.w>.5)uv=fract(uv);
  if(any(lessThan(uv,vec2(0)))||any(greaterThanEqual(uv,vec2(1))))return vec3(0);
  if(u.w<.5)return texelFetch(u_eCookies,ivec2(region.xy+floor(uv*region.zw)),0).rgb;
  vec2 q=uv*region.zw-.5,f=fract(q);ivec2 a=ivec2(floor(q)),lo=ivec2(region.xy),hi=ivec2(region.zw)-1;
  return mix(mix(texelFetch(u_eCookies,lo+clamp(a,ivec2(0),hi),0).rgb,texelFetch(u_eCookies,lo+clamp(a+ivec2(1,0),ivec2(0),hi),0).rgb,f.x),mix(texelFetch(u_eCookies,lo+clamp(a+ivec2(0,1),ivec2(0),hi),0).rgb,texelFetch(u_eCookies,lo+clamp(a+ivec2(1),ivec2(0),hi),0).rgb,f.x),f.y);
}
vec2 eDisk(vec2 a){if(a.x==0.0&&a.y==0.0)return vec2(0);bool wide=abs(a.x)>abs(a.y);float r=wide?a.x:a.y,angle=.78539816339*(wide?a.y/a.x:2.0-a.x/a.y);return r*vec2(cos(angle),sin(angle));}
vec3 eSurfaceLighting(vec3 p,vec3 normal,bool fog,vec3 viewRay,vec3 biasNormal,
  vec3 observer,float roughness,float sheen,out vec3 specular){
  vec3 sum=vec3(0);
  specular=vec3(0);
  float gloss=1.0-roughness;
  bool shiny=sheen>0.0&&gloss>0.0&&dot(normal,observer)>0.0;
  for(int i=0;i<32;i++){
    if(i>=u_eCount||(fog&&i>=u_eFogCount))break;if(u_ePick>0&&i!=u_ePick-1)continue;
    vec4 c=eRow(i,4),params=eRow(i,5);float power=fog?c.w:params.x;if(power<=0.0)continue;
    vec4 at=eRow(i,0),n=eRow(i,1),u=eRow(i,2),v=eRow(i,3);
    if(distance(p,at.xyz)>at.w+length(vec2(u.w,v.w)))continue;
    vec3 transmission=eCookie(i,p);if(max(transmission.r,max(transmission.g,transmission.b))<=0.0)continue;
    int type=int(n.w),grid=fog?1:int(params.y);float total=0.0,lit=0.0,shine=0.0;
    for(int j=0;j<64;j++){
      int count=type==2?grid:type>=3?1:grid*grid;if(j>=count)break;
      vec2 q=vec2(2.0*(float(j%grid)+.5)/float(grid)-1.0,2.0*(float(j/grid)+.5)/float(grid)-1.0);
      if(type==1)q=eDisk(q);if(type==2)q.y=0.0;
      vec3 sampleAt=at.xyz+(type<3?q.x*(type==2?max(0.0,u.w-v.w):u.w)*u.xyz+q.y*v.w*v.xyz:vec3(0));
      vec3 delta=sampleAt-p;float d=length(delta);if(d<=params.w||d>=at.w)continue;vec3 dir=delta/d;
      float facing=-dot(dir,n.xyz),receive=fog?1.0:max(0.0,dot(normal,dir));
      float angular=type>=3?1.0:type==2?1.0:max(0.0,params.z>=2.0?abs(facing):facing);
      if(type==3){float outer=u.w,inner=v.w;if(facing<outer)continue;float edge=inner==outer?1.0:clamp((facing-outer)/(inner-outer),0.0,1.0);angular*=edge*edge*(3.0-2.0*edge);}
      float amount=receive*angular*pow(1.0-d/at.w,2.0);total+=amount;
      bool shadows=mod(params.z,2.0)>.5&&(!fog||eRow(i,10).y>.5);
      vec3 origin=p+(fog?vec3(0):biasNormal*params.w);
      float visible=shadows?eShadow(origin,dir,d,params.w)*eCutoutShadow(origin,sampleAt,fog&&type>=3?0.0:params.w):1.0;
      lit+=amount*visible;
      if(shiny){
        vec3 h=dir+observer;
        h*=inversesqrt(max(dot(h,h),1e-16));
        shine+=amount*visible*sheen*gloss*pow(max(0.0,dot(normal,h)),4.0+96.0*gloss*gloss);
      }
    }
    float count=float(type==2?grid:type>=3?1:grid*grid),visibility=total>0.0?lit/total:0.0;
    float steps=eRow(i,10).x;
    if(steps>1.0){
      float resolved=total*floor(visibility*(steps-1.0)+.5)/(steps-1.0);
      shine*=resolved/max(lit,1e-8);
      lit=resolved;
    }
    if(shiny)specular+=c.rgb*transmission*(power*shine/max(count,1.0));
    sum+=(fog?eSRGB(c.rgb):c.rgb)*transmission*(power*lit/max(count,1.0));
  }
  return sum;
}
vec3 eLighting(vec3 p,vec3 normal,bool fog,vec3 viewRay,vec3 biasNormal){
  vec3 unused;
  return eSurfaceLighting(p,normal,fog,viewRay,biasNormal,vec3(0),1.0,0.0,unused);
}
vec3 eLighting(vec3 p,vec3 normal,bool fog,vec3 viewRay){return eLighting(p,normal,fog,viewRay,normal);}
vec3 ePaint(vec3 rgb,vec3 p,vec3 n){return eSRGB(min(vec3(1),eLinear(rgb)*(vec3(1)+eLighting(p,n,false,vec3(0)))));}
`,Xr=(e,t)=>e?.length===t.length&&t.every((r,a)=>r===e[a]),u0=[1,1,1];function f0(e,t,{table:r,textureUnit:a},i,n){let s=n.KIT,o=n.AreaLights??s?.areaLights,l=n.LightCookies??s?.lightCookies,f=s?.shadowCutouts;if(!o||!l)return{prepare:()=>null,compose:(H,Q,Se,ge,xe)=>xe,fog:()=>{}};let c=r(352,26,i),d=r(1024,28,i),u=t.texture();a(25,u),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,1,1,0,e.RGBA,e.FLOAT,new Float32Array([1,1,1,0]));let m=t.texture(),g=t.allocate("Texture"),p=t.texture(),v=t.allocate("Framebuffer"),x=t.allocate("VertexArray"),b=t.allocate("Texture"),y,_=[];e.activeTexture(e.TEXTURE0+30),e.bindTexture(e.TEXTURE_2D_ARRAY,b);for(let H of[e.TEXTURE_MIN_FILTER,e.TEXTURE_MAG_FILTER])e.texParameteri(e.TEXTURE_2D_ARRAY,H,e.NEAREST);let A,w,k,T,R=[],h,E=[],F,B,z,M,S,I,D,L,P,j=0,U=t.allocate("Texture"),O=t.allocate("Framebuffer"),q,W=[],Y,K;e.activeTexture(e.TEXTURE0+25),e.bindTexture(e.TEXTURE_3D,U);for(let H of[e.TEXTURE_MIN_FILTER,e.TEXTURE_MAG_FILTER])e.texParameteri(e.TEXTURE_3D,H,e.LINEAR);for(let H of[e.TEXTURE_WRAP_S,e.TEXTURE_WRAP_T,e.TEXTURE_WRAP_R])e.texParameteri(e.TEXTURE_3D,H,e.CLAMP_TO_EDGE);e.texImage3D(e.TEXTURE_3D,0,e.RGBA16F,1,1,1,0,e.RGBA,e.FLOAT,new Float32Array([.35,.35,.35,1]));let ae=new WeakMap,te=new WeakMap,pe=1,oe,$,ne,G=!1,J,X;e.activeTexture(e.TEXTURE0+29),e.bindTexture(e.TEXTURE_3D,g);for(let H of[e.TEXTURE_MIN_FILTER,e.TEXTURE_MAG_FILTER])e.texParameteri(e.TEXTURE_3D,H,e.LINEAR);for(let H of[e.TEXTURE_WRAP_S,e.TEXTURE_WRAP_T,e.TEXTURE_WRAP_R])e.texParameteri(e.TEXTURE_3D,H,e.CLAMP_TO_EDGE);e.texImage3D(e.TEXTURE_3D,0,e.R16F,1,1,1,0,e.RED,e.FLOAT,new Float32Array([1e3]));function re(H,Q,Se,ge=!1,xe,ye=[]){let Te=o.prepare(Q.areaLights===!0?H.areaLights:Q.areaLights??H.areaLights,{time:Se}),Fe=Q.volumeLighting??H.volumeLighting,Re=Fe?s.atmosphere.lighting(Fe,H.pal,{time:Se}):null,Oe=[...Re?.point?[Re.point]:[],...Re?.locals??[]],je=[...Te.map(ee=>({...ee,type:ee.shape==="rectangle"?0:ee.shape==="disk"?1:2,surface:ee.intensity,volume:Q.volumeLocalLights===!1?0:ee.volumeIntensity})),...Oe.filter(ee=>ee.intensity||ee.surfaceIntensity).map(ee=>({...ee,type:ee.direction?3:4,normal:ee.direction??[0,0,1],half:[0,0],u:[1,0,0],v:[0,1,0],linearRGB:ee.rgb.map(ve=>ve<=.04045?ve/12.92:((ve+.055)/1.055)**2.4),surface:ee.surfaceIntensity??0,volume:Q.volumeLocalLights===!1?0:ee.intensity,sampleGrid:1,shadows:ee.castsShadow,bias:.025,cookie:ee.cookie?.projection}))];if(je.sort((ee,ve)=>+(ve.volume>0)-+(ee.volume>0)),je.length>32)throw new RangeError("Native emitter lighting supports up to 32 active shaped/volume lights");if(!je.length&&!Fe?.sun&&!H.atmosphere?.some(ee=>ee.lit))return null;if(!e.getExtension("EXT_color_buffer_float"))throw new Error("Native emitter lighting needs EXT_color_buffer_float");let de=je.some(ee=>ee.shadows)&&f?f.prepare(H,{time:Se,interfaceTime:Q.interfaceTime,enabled:Q.cutoutShadows!==!1,shadowShells:Q.shadowShells,surfaces:Q.spriteSurfaces===!1?!1:H.spriteSurfaces,sprites:Q.spriteAtlases===!0?H.spriteAtlases:Q.spriteAtlases??H.spriteAtlases,atlasMode:Q.spriteAtlasMode}):[],Ue=de.map(ee=>ee.image),Ce=[...new Set([...je.map(ee=>ee.cookie?.image).filter(Boolean),...Ue])],ke=new Map,_e=0,me=0,Ne=0,st=Math.min(i,1024);for(let ee of Ce){if(ee.width>st||ee.height>i)throw new RangeError("Light cookie or cutout exceeds native atlas limits");if(_e+ee.width>st&&(_e=0,me+=Ne,Ne=0),me+ee.height>i)throw new RangeError("Light cookie and cutout atlas is full");ke.set(ee,[_e,me,ee.width,ee.height]),_e+=ee.width,Ne=Math.max(Ne,ee.height)}let tt=Math.max(1,me+Ne);if(a(27,m),!Xr(h,Ce)){let ee=new Uint8Array(st*tt*4);for(let[ve,[Le,Ae]]of ke)for(let Ge=0;Ge<ve.height;Ge++){let We=((Ae+Ge)*st+Le)*4;if(ve.alpha)for(let et=0;et<ve.width;et++){let ot=Ge*ve.width+et,Be=We+et*4,De=ve.shell?.data;De&&(ee[Be]=De[ot*3],ee[Be+1]=De[ot*3+1],ee[Be+2]=De[ot*3+2]),ee[Be+3]=ve.alpha[ot]}else ee.set(ve.data.subarray(Ge*ve.width*4,(Ge+1)*ve.width*4),We)}e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,st,tt,0,e.RGBA,e.UNSIGNED_BYTE,ee),h=Ce}let Ve=je.some(ee=>ee.shadows)?o.staticSources(H,void 0,void 0,ye):[];if(Re?.shadow?.field){let ee=H.radius??10,ve={min:[-ee,-ee,-ee],max:[ee,ee,ee]},Le=ae.get(Re.shadow.field);Le||(Le={distance:Re.shadow.field,bounds:ve},ae.set(Re.shadow.field,Le)),Ve.push(Le)}(!Xr(E,Ve)||I!==(Q.emitterShadowResolution??48)||D!==Q.emitterShadowRevision)&&(F=o.shadowField(Ve,{resolution:Q.emitterShadowResolution??48}),E=Ve,I=Q.emitterShadowResolution??48,D=Q.emitterShadowRevision,e.activeTexture(e.TEXTURE0+29),e.bindTexture(e.TEXTURE_3D,g),e.texImage3D(e.TEXTURE_3D,0,e.R16F,...F?.size??[1,1,1],0,e.RED,e.FLOAT,F?.data??new Float32Array([1e3]))),e.activeTexture(e.TEXTURE0+29),e.bindTexture(e.TEXTURE_3D,g);let Ke=352*4,Xe=new Float32Array(Ke*(de.length?2:1));je.forEach((ee,ve)=>{let Le=ve*44,Ae=ee.cookie;Xe.set([...ee.at,ee.radius,...ee.normal,ee.type,...ee.u,ee.type===3?ee.outerCos:ee.half[0],...ee.v,ee.type===3?ee.innerCos:ee.half[1],...ee.linearRGB??ee.rgb,ee.volume,ee.surface,ee.points?ee.shape==="line"?ee.points.length:Math.sqrt(ee.points.length):1,(ee.twoSided?2:0)+(ee.shadows?1:0),ee.bias??.025],Le),Ae&&!te.has(Ae.image)&&te.set(Ae.image,pe++),Ae&&(Xe.set(ke.get(Ae.image),Le+24),Xe.set([...Ae.u,+(Ae.image.filter==="linear"),...Ae.v,+!!Ae.wrap],Le+28),Xe.set([...Ae.offset,...Ae.repeat],Le+36)),Xe.set([ee.shadowSteps??0,+(Q.volumeLocalShadows!==!1),Ae?te.get(Ae.image):0,0],Le+40)}),de.forEach(({origin:ee,normal:ve,u:Le,v:Ae,image:Ge,mapping:We,cutoff:et,shellScale:ot=1},Be)=>{let{shell:De}=Ge;Xe.set([...ee,et,...ve,(De?.min??0)*ot,...Le,(De?.max??0)*ot,...Ae,+!!De,...ke.get(Ge),...We],Ke+Be*24)});let ut=Xe.subarray(Ke,Ke+de.length*24);(!Xr(L,ut)||!Xr(P,Ue))&&(L=ut,P=Ue,j++),c.upload(Xe);let ie={u_eData:26,u_eCookies:27,u_eShadow:29,u_eCount:je.length,u_eCutoutCount:de.length,u_ePick:0,u_eFogCount:je.filter(ee=>ee.volume>0).length,u_eShadowMin:F?.min??[0,0,0],u_eShadowSize:F?.size??[1,1,1],u_eShadowStep:F?.step??0,u_eAmbient:Re?.ambient??.35,u_eSun:[...Re?.sun?.direction??[0,1,0],Re?.sun?.intensity??0],u_eSunColor:Re?.sun?.rgb??u0},Pe=Te.filter(ee=>ee.intensity&&(ge?ee.reflection:ee.visible)&&(ee.twoSided||!xe||ee.normal.reduce((ve,Le,Ae)=>ve+Le*(xe.eye[Ae]-ee.at[Ae]),0)>0)),ue=JSON.stringify(Pe.map(ee=>[ee.at,ee.normal,ee.u,ee.v,ee.half,ee.rgb,ee.intensity,ee.shape,ee.cookie?.image&&Ce.indexOf(ee.cookie.image)]));if(ue!==w||k!==h){let ve=Math.max(1,Pe.length*64),Le=new Uint8Array(ve*64*4),Ae=[];Pe.forEach((Ge,We)=>{for(let et=0;et<64;et++)for(let ot=0;ot<64;ot++){let Be=2*(ot+.5)/64-1,De=1-2*(et+.5)/64;if(Ge.shape==="disk"?Be*Be+De*De>1:Ge.shape==="line"?Math.hypot(Math.max(0,Math.abs(Be)*Ge.half[0]-Math.max(0,Ge.half[0]-Ge.half[1])),De*Ge.half[1])>Ge.half[1]:!1)continue;let gt=Ge.cookie?l.sample(Ge.cookie.image,(Be+1)/2,(1-De)/2):u0,mt=(et*ve+We*64+ot)*4;for(let dt=0;dt<3;dt++)Le[mt+dt]=Math.round(255*Ge.rgb[dt]*Math.min(1,Ge.intensity)*gt[dt]);Le[mt+3]=255}for(let[et,ot]of[[0,0],[1,0],[0,1],[0,1],[1,0],[1,1]])Ae.push(...Ge.at.map((Be,De)=>Be+Ge.u[De]*(et*2-1)*Ge.half[0]+Ge.v[De]*(1-ot*2)*Ge.half[1]),We*64+.5+et*63,.5+ot*63)}),A={width:ve,height:64,pixels:Le,vertices:Float32Array.from(Ae)},w=ue,k=h}return{areas:Te,count:je.length,shadow:F,cutoutRevision:j,active:!0,surface:je.some(ee=>ee.surface>0),uniforms:ie,areas:Te,rows:Xe,world:H,frame:Q,time:Se,capture:ge,display:A?.vertices.length?A:null}}function V(H,Q,Se){if(!H)return;let ge=Se.atmosphere===!1?[]:(Q.atmosphere??[]).filter(Ce=>Ce.lit);if(!ge.length)return;let xe=[1/0,1/0,1/0],ye=[-1/0,-1/0,-1/0],Te=Q.radius??10;for(let Ce of ge){let ke=Ce.min,_e=Ce.max;!ke&&Ce.type==="sphere"&&(ke=Ce.at.map(me=>me-Ce.radius),_e=Ce.at.map(me=>me+Ce.radius)),!ke&&Ce.type==="shaft"&&(ke=Ce.from.map((me,Ne)=>Math.min(me,Ce.to[Ne])-Ce.radius),_e=Ce.from.map((me,Ne)=>Math.max(me,Ce.to[Ne])+Ce.radius)),ke||(ke=[-Te,Ce.bottom??-Te,-Te],_e=[Te,Ce.top??Te,Te]);for(let me=0;me<3;me++)xe[me]=Math.min(xe[me],ke[me]),ye[me]=Math.max(ye[me],_e[me])}let Fe=Se.emitterFogResolution??48;if(!Number.isSafeInteger(Fe)||Fe<8||Fe>128)throw new RangeError("Emitter fog resolution must be 8..128");let Re=ye.map((Ce,ke)=>Ce-xe[ke]),Oe=Math.max(...Re)/(Fe-1),je=Re.map(Ce=>Math.max(2,Math.ceil(Ce/Oe-1e-9)+1));e.activeTexture(e.TEXTURE0+25),e.bindTexture(e.TEXTURE_3D,U);let de=[...xe,...Re,Fe,H.shadow,H.cutoutRevision,...H.uniforms.u_eSun,...H.uniforms.u_eSunColor,H.uniforms.u_eAmbient],Ue=H.rows.subarray(0,H.uniforms.u_eFogCount*44);if(!Xr(Y,de)||!Xr(K,Ue)){Y=de,K=Ue.slice(),Xr(W,je)||(e.texImage3D(e.TEXTURE_3D,0,e.RGBA16F,...je,0,e.RGBA,e.FLOAT,null),W=je),q??(q=t.program(`#version 300 es
precision highp float;void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.0-1.0,0,1);}`,`#version 300 es
precision highp float;${Ni}
uniform vec3 u_fogMin,u_fogExtent,u_fogSize;uniform int u_fogSlice;out vec4 color;void main(){vec3 p=u_fogMin+vec3(gl_FragCoord.xy-.5,float(u_fogSlice))/(u_fogSize-1.0)*u_fogExtent;vec3 light=vec3(u_eAmbient)+eLighting(p,vec3(0),true,vec3(0));if(u_eSun.w>0.0)light+=u_eSunColor*u_eSun.w*eShadow(p,u_eSun.xyz,20.0,.025);color=vec4(light,1);}`)),e.bindFramebuffer(e.FRAMEBUFFER,O),e.drawBuffers([e.COLOR_ATTACHMENT0]),e.viewport(0,0,je[0],je[1]),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),e.disable(e.SCISSOR_TEST),e.useProgram(q.p),q.set({...H.uniforms,u_fogMin:xe,u_fogExtent:Re,u_fogSize:je}),e.bindVertexArray(x);for(let Ce=0;Ce<je[2];Ce++)e.framebufferTextureLayer(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,U,0,Ce),q.set({u_fogSlice:Ce}),e.drawArrays(e.TRIANGLES,0,3);e.bindFramebuffer(e.FRAMEBUFFER,null)}Object.assign(H.uniforms,{u_eFogField:25,u_eFogMin:xe,u_eFogExtent:Re,u_eFogSize:je})}function Z(H,Q,Se,ge,xe){if(!H?.surface||!Q.count)return xe;if(oe!==Q||$!==Q.data||ne!==Q.renderMetadata){B=null,$=Q.data,G=!Q.anim;for(let ke=0;ke<Q.count&&G;ke++)G=(Math.round(Q.data[ke*16+11])&15)===0;oe=Q,ne=Q.renderMetadata}let ye=G&&!Q.anim&&B?.length===Q.count*8&&H.frame.changedRows?.length===0,Te=B?.length===Q.count*8?B:new Float32Array(Q.count*8);if(!ye){let ke=s.splatFrames.create(Q,Se,s.M);for(let _e=0;_e<Q.count;_e++){let me=_e*8,Ne=_e*16,st=ke(_e),tt=st.normal,Ve=st.position();(Math.round(Q.data[Ne+11])&15)!==0&&(G=!1),Te.set([...Ve,Q.data[Ne+3],...tt??[0,0,0],Q.data[Ne+7]],me),(Math.round(Q.data[Ne+11])&352||!tt)&&(Te[me+3]=0)}}B=Te;let Fe=!Xr(z,Te),Re=xe?ge:null;if(!Fe&&Xr(M,H.rows)&&(Re===null?S===null:Xr(S,Re))&&J===F&&X===H.cutoutRevision)return a(21,p),!0;Fe&&(d.upload(Te),z=Te.slice());let Oe=M,je=Fe||J!==F||X!==H.cutoutRevision;M=H.rows.slice(),S=Re?.slice()??null,J=F,X=H.cutoutRevision,xe||a(21,u);let de=[512,Math.max(1,Math.ceil(Q.count/512))],Ue=`#version 300 es
precision highp float;void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.0-1.0,0,1);}`;y??(y=t.program(Ue,`#version 300 es
precision highp float;${Ni}
uniform highp sampler2D u_eReceivers;uniform int u_eReceiverCount;out vec4 color;void main(){ivec2 p=ivec2(gl_FragCoord.xy);int i=p.x+p.y*512;if(i>=u_eReceiverCount){color=vec4(0);return;}vec4 at=texelFetch(u_eReceivers,ivec2(p.x*2,p.y),0),n=texelFetch(u_eReceivers,ivec2(p.x*2+1,p.y),0);color=vec4(at.w>0.0?eLighting(at.xyz,normalize(n.xyz),false,vec3(0)):vec3(0),1);}`)),T??(T=t.program(Ue,`#version 300 es
precision highp float;${Ni}
uniform highp sampler2D u_eReceivers,u_eBase;uniform highp sampler2DArray u_eBaked;uniform bool u_eHasBase;uniform int u_eReceiverCount;out vec4 color;void main(){ivec2 p=ivec2(gl_FragCoord.xy);int i=p.x+p.y*512;if(i>=u_eReceiverCount){color=vec4(0);return;}vec4 n=texelFetch(u_eReceivers,ivec2(p.x*2+1,p.y),0),base=u_eHasBase?texelFetch(u_eBase,p,0):vec4(1,1,1,0);vec3 light=vec3(0);for(int j=0;j<32;j++){if(j>=u_eCount)break;light+=texelFetch(u_eBaked,ivec3(p,j),0).rgb;}vec3 rgb=vec3(mod(n.w,256.0),mod(floor(n.w/256.0),256.0),floor(n.w/65536.0))/255.0,lit=eSRGB(min(vec3(1),eLinear(rgb)*(vec3(1)+light)));color=vec4(lit/max(rgb,vec3(.00001))*(base.w>0.0?base.rgb:vec3(1)),1);}`));let Ce=je;if(e.activeTexture(e.TEXTURE0+30),e.bindTexture(e.TEXTURE_2D_ARRAY,b),!Xr(_,[...de,H.count])){if(de[0]*de[1]*H.count>16777216)throw new RangeError("Emitter receiver lighting exceeds its texel budget");e.texImage3D(e.TEXTURE_2D_ARRAY,0,e.RGBA16F,...de,Math.max(1,H.count),0,e.RGBA,e.FLOAT,null),_=[...de,H.count],Ce=!0}e.bindFramebuffer(e.FRAMEBUFFER,v),e.drawBuffers([e.COLOR_ATTACHMENT0]),e.viewport(0,0,...de),e.disable(e.DEPTH_TEST),e.disable(e.BLEND),e.disable(e.SCISSOR_TEST),e.colorMask(!0,!0,!0,!0),e.bindVertexArray(x),e.useProgram(y.p),y.set({...H.uniforms,u_eReceivers:28,u_eReceiverCount:Q.count});for(let ke=0;ke<H.count;ke++)!Ce&&Xr(Oe?.subarray(ke*44,ke*44+44),H.rows.subarray(ke*44,ke*44+44))||(e.framebufferTextureLayer(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,b,0,ke),y.set({u_ePick:ke+1}),e.drawArrays(e.TRIANGLES,0,3));if(!Xr(R,de)){if(a(30,p),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,...de,0,e.RGBA,e.FLOAT,null),e.bindFramebuffer(e.FRAMEBUFFER,v),e.framebufferTexture2D(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,e.TEXTURE_2D,p,0),e.drawBuffers([e.COLOR_ATTACHMENT0]),e.checkFramebufferStatus(e.FRAMEBUFFER)!==e.FRAMEBUFFER_COMPLETE)throw new Error("Emitter lighting target is incomplete");R=de}return e.bindFramebuffer(e.FRAMEBUFFER,v),e.framebufferTexture2D(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,e.TEXTURE_2D,p,0),e.viewport(0,0,...de),e.disable(e.DEPTH_TEST),e.disable(e.BLEND),e.disable(e.SCISSOR_TEST),e.colorMask(!0,!0,!0,!0),e.useProgram(T.p),T.set({...H.uniforms,u_eReceivers:28,u_eBaked:30,u_eBase:21,u_eHasBase:+xe,u_eReceiverCount:Q.count}),e.bindVertexArray(x),e.drawArrays(e.TRIANGLES,0,3),a(21,p),e.bindFramebuffer(e.FRAMEBUFFER,null),!0}return{prepare:re,compose:Z,fog:V}}var ex=`#version 300 es
precision highp float;
layout(location=0) in vec3 a_pixel;
layout(location=1) in vec3 a_rgb;
uniform vec2 u_size;
flat out vec3 v_rgb;
flat out float v_depth;
void main() {
  vec2 uv = (a_pixel.xy + .5) / u_size;
  gl_Position = vec4(2.0 * uv.x - 1.0, 1.0 - 2.0 * uv.y, 0.0, 1.0);
  gl_PointSize = 1.0;
  v_depth = a_pixel.z;
  v_rgb = a_rgb;
}`,tx=`#version 300 es
precision highp float;
uniform sampler2D u_ownerDepth;
uniform vec2 u_depthRange;
flat in vec3 v_rgb;
flat in float v_depth;
out vec4 color;
void main() {
  vec4 owner = texelFetch(u_ownerDepth, ivec2(gl_FragCoord.xy), 0);
  float z = dot(round(owner.rgb * 255.0), vec3(1.0, 256.0, 65536.0)) / 16777215.0;
  if (owner.a > .5 && v_depth > mix(u_depthRange.x, u_depthRange.y, z) + .0001) discard;
  color = vec4(v_rgb, 1.0);
}`;function d0(e,t,r,a){let i=t.program(ex,tx),n=t.allocate("VertexArray"),s=t.allocate("Buffer");e.bindVertexArray(n),e.bindBuffer(e.ARRAY_BUFFER,s);for(let o=0;o<2;o++)e.enableVertexAttribArray(o),e.vertexAttribPointer(o,3,e.FLOAT,!1,24,o*12);return function(l,f,c,d,u,m,g=[]){let p=[],v=(b,y,_,A,w,k)=>p.push(b,y,_,A/255,w/255,k/255);a(l,f,c,v);for(let b of g)v(...b);if(!p.length)return;e.bindFramebuffer(e.FRAMEBUFFER,d),e.viewport(0,0,f,c),e.disable(e.DEPTH_TEST),e.disable(e.BLEND),e.bindVertexArray(n),e.bindBuffer(e.ARRAY_BUFFER,s),e.bufferData(e.ARRAY_BUFFER,Float32Array.from(p),e.DYNAMIC_DRAW),r(3,u),e.useProgram(i.p),i.set({u_size:[f,c],u_ownerDepth:3,u_depthRange:m});let x=e.isEnabled(e.DITHER);e.disable(e.DITHER),e.drawArrays(e.POINTS,0,p.length/6),x&&e.enable(e.DITHER)}}function p0(e,t,r,a){let n=t.allocate("Buffer"),s=t.allocate("VertexArray"),o=r(),l=t.program(`#version 300 es
precision highp float;
layout(location=0) in vec2 a_sample;
uniform vec2 u_size;
flat out vec2 v_sample;
void main(){
  ivec2 at=ivec2(gl_VertexID&255,gl_VertexID>>8);
  gl_Position=vec4((vec2(at)+.5)/u_size*2.-1.,0.,1.);
  gl_PointSize=1.;
  v_sample=a_sample;
}`,`#version 300 es
precision highp float;
uniform highp sampler2D u_depth;
flat in vec2 v_sample;
out vec4 packedDepth;
void main(){
  ivec2 at=ivec2(v_sample);
  packedDepth=texelFetch(u_depth,ivec2(at.x,textureSize(u_depth,0).y-1-at.y),0);
}`);return e.bindVertexArray(s),e.bindBuffer(e.ARRAY_BUFFER,n),e.enableVertexAttribArray(0),e.vertexAttribPointer(0,2,e.FLOAT,!1,8,0),function(c,d,u){let m=c.size;if(!m)return new Map;let g=Math.min(256,m),p=Math.ceil(m/256),v=new Float32Array(m*2),x=new Uint8Array(g*p*4),b=0;for(let w of c.values())v.set(w,b),b+=2;o.resize(g,p),e.bindFramebuffer(e.FRAMEBUFFER,o.framebuffer),e.viewport(0,0,g,p),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),e.bindVertexArray(s),e.bindBuffer(e.ARRAY_BUFFER,n),e.bufferData(e.ARRAY_BUFFER,v,e.STREAM_DRAW),a(3,d),e.useProgram(l.p),l.set({u_depth:3,u_size:[g,p]});let y=e.isEnabled(e.DITHER);e.disable(e.DITHER),e.drawArrays(e.POINTS,0,m),y&&e.enable(e.DITHER),e.readPixels(0,0,g,p,e.RGBA,e.UNSIGNED_BYTE,x);let _=new Map,A=(u[1]-u[0])/16777215;b=0;for(let w of c.keys())x[b+3]&&_.set(w,u[0]+A*(x[b]+256*x[b+1]+65536*x[b+2])),b+=4;return _}}var Gi=Symbol("inspection depth capture"),rx=`#version 300 es
precision highp float;
uniform sampler2D u_depth;
uniform vec4 u_probes[160];
uniform vec4 u_states[32];
out vec4 color;
void main(){
 int i=int(gl_FragCoord.x);float visible=0.0;
 for(int j=0;j<5;j++){
  if(float(j)>=u_states[i].z)break;
  vec4 p=u_probes[i*5+j];
  float depth=texture(u_depth,vec2(p.x,1.0-p.y)).r;
  visible+=float(u_states[i].y<.5||depth+p.w>=p.z);
 }
 color=vec4(vec3(visible/u_states[i].z*u_states[i].x),1);
}`,ax=`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_scene,u_visibility,u_label,u_font;
uniform vec2 u_size,u_anchor;
uniform vec4 u_rect,u_labelRect,u_lens,u_crop,u_ripple;
uniform vec3 u_color;
uniform float u_width,u_corner,u_time,u_period;
uniform int u_slot,u_chars[64],u_count;
out vec4 color;
float segment(vec2 p,vec2 a,vec2 b){vec2 d=b-a;float t=clamp(dot(p-a,d)/max(dot(d,d),.00001),0.0,1.0);return length(p-a-t*d);}
bool inside(vec2 p,vec4 r){return all(greaterThanEqual(p,r.xy))&&all(lessThan(p,r.xy+r.zw));}
void over(vec3 rgb,float a){color=vec4(rgb*a+color.rgb*(1.0-a),a+color.a*(1.0-a));}
void main(){
 float opacity=texelFetch(u_visibility,ivec2(u_slot,0),0).r;if(opacity<=0.0)discard;
 vec2 p=vec2(gl_FragCoord.x,u_size.y-gl_FragCoord.y);color=vec4(0);
 if(u_lens.z>0.0&&inside(p,u_lens)){
  vec2 source=floor(u_crop.xy+(p-u_lens.xy)/u_lens.zw*u_crop.zw);
  over(texture(u_scene,vec2((source.x+.5)/u_size.x,1.0-(source.y+.5)/u_size.y)).rgb,1.0);
 }
 if(u_count>0){
  float cell=u_ripple.w;vec2 grid=floor(p/cell),center=(grid+.5)*cell;
  float radius=min(u_ripple.y,mod(u_time,u_period)*u_ripple.x);
  float wave=max(0.0,1.0-abs(length(center-u_anchor)-radius)/u_ripple.z)*(1.0-radius/u_ripple.y);
  int ch=int(mod(grid.x*13.0+grid.y*7.0+floor(u_time*7.0),float(u_count)));
  int index=u_chars[ch];ivec2 pos=ivec2(mod(p,cell)/cell*vec2(6,8));
  ivec2 texel=ivec2(index%64*6,index/64*8)+pos;
  float bit=texelFetch(u_font,texel,0).r;over(u_color,bit*wave*.65);
 }
 float line=1e6;vec2 a=u_rect.xy,b=a+u_rect.zw;
 for(int j=0;j<4;j++){
  vec2 sign=vec2(j%2==0?1:-1,j<2?1:-1),q=vec2(j%2==0?a.x:b.x,j<2?a.y:b.y);
  line=min(line,segment(p,q,q+vec2(sign.x*min(u_corner,u_rect.z*.5),0)));
  line=min(line,segment(p,q,q+vec2(0,sign.y*min(u_corner,u_rect.w*.5))));
 }
 vec2 delta=abs(p-u_anchor);
 if((delta.x>=3.0&&delta.x<=7.0&&delta.y<=u_width*.5)||(delta.y>=3.0&&delta.y<=7.0&&delta.x<=u_width*.5))line=0.0;
 line=min(line,segment(p,vec2(b.x,a.y),u_labelRect.xy));
 if(u_lens.z>0.0){
  vec2 a=u_lens.xy,b=a+u_lens.zw;
  line=min(line,min(min(segment(p,a,vec2(b.x,a.y)),segment(p,vec2(b.x,a.y),b)),min(segment(p,b,vec2(a.x,b.y)),segment(p,vec2(a.x,b.y),a))));
 }
 if(line<=u_width*.5)over(u_color,1.0);
 if(inside(p,u_labelRect)){
  vec4 label=texelFetch(u_label,ivec2(p-u_labelRect.xy),0);over(label.rgb,label.a);
 }
 color*=opacity;
}`,nx=`#version 300 es
precision highp float;
uniform sampler2D u_scene;
uniform vec2 u_size;
out vec4 color;
void main(){color=texture(u_scene,gl_FragCoord.xy/u_size);}`;function h0(e,{api:t,program:r,resources:a,target:i,textureUnit:n,fullscreen:s,maxSize:o,viewportLimit:l}){let f=i(),c=i(),d=i(),u=a.texture(),m=a.texture(),g=r(rx),p=r(ax),v=r(nx),x=new Map,b,y,_=(A,w,k,T,R=e.RGBA)=>{n(0,A),e.texImage2D(e.TEXTURE_2D,0,R===e.RED?e.R8:e.RGBA8,w,k,0,R,e.UNSIGNED_BYTE,T)};return function(w,k,T,R,h,E,F){if(R>Math.min(o,l[0])||h>Math.min(o,l[1]))throw new RangeError("Inspection frame exceeds texture limit");f.resize(R,h);let B,z=(L,P,j)=>{B={camera:j},d.resize(R,h),n(0,P),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),e.disable(e.SCISSOR_TEST),e.colorMask(!0,!0,!0,!0),s(v,d.framebuffer,R,h,{u_scene:0,u_size:[R,h]})};if(F(w,{...k,[Gi]:z},R,h,f.framebuffer),!B)throw new Error("Inspection could not capture the scene camera");let M=t.plan(T,{world:w,time:k.interfaceTime??k.time??w.lookSnapshot?.time??0,sceneTime:k.time??w.lookSnapshot?.time??0,width:R,height:h,camera:B.camera,focus:k.inspectionFocus});if(E||(e.canvas.width!==R&&(e.canvas.width=R),e.canvas.height!==h&&(e.canvas.height=h)),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),e.disable(e.SCISSOR_TEST),e.colorMask(!0,!0,!0,!0),n(0,f.textures[0]),s(v,E,R,h,{u_scene:0,u_size:[R,h]}),!M.targets.length)return;let S=t.font(T);if(b!==S){let L=[...S],P=Math.ceil(L.length/64)*8,j=new Uint8Array(384*P);if(y=new Map,L.forEach(([U,O],q)=>{y.set(U,q);for(let W=0;W<8;W++)j.set(O.subarray(W*6,W*6+6),(Math.floor(q/64)*8+W)*384+q%64*6)}),P>o)throw new RangeError("Inspection glyph atlas exceeds texture limit");_(m,384,P,j,e.RED),b=S,x.clear()}let I=new Float32Array(640),D=new Float32Array(128);M.targets.forEach((L,P)=>{I.set(L.probes.flat(),P*20),D[P*4]=L.coverage,D[P*4+1]=+L.occlusion,D[P*4+2]=L.probes.length}),c.resize(M.targets.length,1),n(0,d.textures[0]),s(g,c.framebuffer,M.targets.length,1,{u_depth:0,u_probes:I,u_states:D}),n(0,f.textures[0]),n(1,c.textures[0]),n(3,m),e.enable(e.BLEND),e.blendEquation(e.FUNC_ADD),e.blendFuncSeparate(e.ONE,e.ONE_MINUS_SRC_ALPHA,e.ONE,e.ONE_MINUS_SRC_ALPHA);for(let L=0;L<M.targets.length;L++){let P=M.targets[L],j=JSON.stringify([P.text,P.style,P.label.slice(2)]),U=x.get(j);U||(U=t.labels(P,S),x.size>=128&&x.clear(),x.set(j,U)),_(u,U.w,U.h,U.data),n(2,u),n(0,f.textures[0]);let O=new Int32Array(64),q=[...P.ripple?.chars??""];q.forEach((oe,$)=>{if(!y.has(oe))throw new RangeError("Missing inspection ripple glyph: "+oe);O[$]=y.get(oe)});let W=P.ripple,Y=[P.rect,P.label,[P.anchor[0]-(W?.radius??8),P.anchor[1]-(W?.radius??8),(W?.radius??8)*2,(W?.radius??8)*2]];P.lens&&Y.push(P.lens.rect);let K=Math.max(0,Math.floor(Math.min(...Y.map(oe=>oe[0]))-2)),ae=Math.max(0,Math.floor(Math.min(...Y.map(oe=>oe[1]))-2)),te=Math.min(R,Math.ceil(Math.max(...Y.map(oe=>oe[0]+oe[2]))+2)),pe=Math.min(h,Math.ceil(Math.max(...Y.map(oe=>oe[1]+oe[3]))+2));e.enable(e.SCISSOR_TEST),e.scissor(K,h-pe,te-K,pe-ae),s(p,E,R,h,{u_scene:0,u_visibility:1,u_label:2,u_font:3,u_size:[R,h],u_anchor:P.anchor,u_rect:P.rect,u_labelRect:P.label,u_lens:P.lens?.rect??[0,0,0,0],u_crop:P.lens?.crop??[0,0,0,0],u_ripple:W?[W.speed,W.radius,W.width,W.cell]:[0,1,1,1],u_period:W?.period??1,u_time:M.time,u_color:P.style.rgb,u_width:P.style.width,u_corner:P.style.corner,u_slot:L,u_chars:O,u_count:q.length})}e.disable(e.SCISSOR_TEST),e.disable(e.BLEND),e.activeTexture(e.TEXTURE0)}}function m0(e,t,r,a,i,n,s=1/0,o){let l=t.water!==!1&&t.reflections!==!1&&e.water?.reflectionPlanes;if(!l?.length)return null;if(!n)throw new TypeError("Water captures require KIT.reflection in the toolkit");let f=t.reflectionScale??.5,c=t.reflectionMaxSize??512;if(!Number.isFinite(f)||f<=0||f>1||!Number.isSafeInteger(c)||c<1||c>2048)throw new RangeError("Reflection scale must be in (0,1] and max size in [1,2048]");let d=new Map;for(let T of e.reflections??[]){let R=n.plane(T);if(d.has(R.id))throw new RangeError("Duplicate reflection plane "+R.id);d.set(R.id,R)}let u=Math.min(f,c/Math.max(a,i),s/(2*Math.max(a,i))),m=new Float32Array(4),g=new Float32Array(4),p=t.reflectionProxies!==!1&&e.water.reflectionRoutes,v=p&&new Map,x=(T,R)=>-r.view[14]-(r.setback??0)-[2,6,10].reduce((h,E,F)=>{let B=r.view[E],z=R?B<0:B>0;return h+B*(z?T.max[F]:T.min[F])},0),b=l.map((T,R)=>{let h=d.get(T);if(!h)throw new RangeError("Unknown water reflection plane "+T);if(Math.abs(h.normal[1]-1)>1e-6)throw new RangeError("Water reflection planes must face up");if(g[R]=h.at[1],p){let z=p.filter(D=>D.binding.plane===T),M=Math.max(...z.map(({binding:D,bounds:L})=>D.proxy?n.proxy.planarWeight(D.proxy,x(L,!1)):1)),S=Math.min(...z.map(({binding:D,bounds:L})=>D.proxy?n.proxy.planarWeight(D.proxy,x(L,!0)):1)),I=z.some(D=>D.binding.proxy);if(v.set(T,{plane:T,proxy:I,min:S,max:M}),M<=1e-6)return null}let E=n.captureView(r.view,h,r.eye);if(!E)return null;let F=r.eye.slice();F[1]=2*h.at[1]-F[1];let B=E.equation.slice();return B[3]-=E.bias,{slot:R,plane:h,equation:B,camera:{...r,eye:F,view:E.view}}}).filter(Boolean),y=Math.max(1,Math.round(a*u)),_=Math.max(1,Math.round(i*u)),A=o?.(b.map(T=>T.plane.id)),w=[];for(let T of b){let R=A?.get(T.plane.id)??1;R&&(m[T.slot]=1,w.push({...T,width:Math.max(1,Math.round(y*R)),height:Math.max(1,Math.round(_*R))}))}let k=v&&[...v.values()].map(T=>({plane:T.plane,path:w.some(R=>R.plane.id===T.plane)?T.proxy&&T.min<1?"planar+environment":"planar":T.proxy?"environment":"material",minPlanarWeight:T.min,maxPlanarWeight:T.max}));return{captures:w,active:m,heights:g,count:l.length,width:y,height:_,grid:[2,Math.ceil(l.length/2)],...k&&{sources:k}}}function v0(e,t,r,a){if(!t.select)return e;let i=e.data.slice(),n=a.KIT.splatFrames.create(e,r,a.KIT.M);for(let s=0;s<e.count;s++){let o=n(s).position();t.select(s,...o,e)||(i[s*16+3]=0)}return{...e,data:i}}var ix=`
uniform vec3 u_envEye, u_envRight, u_envUp, u_envBack;
uniform vec4 u_envCamera; // tangent, aspect, orthographic, eye setback
uniform vec2 u_envSkyView;
uniform float u_envHorizon;
vec2 envScreen(vec2 pixel, vec2 size) { return 2.0 * pixel / size - 1.0; }
vec3 envOffset(vec2 p) { return p.x * u_envRight + p.y * u_envUp; }
vec3 envSkyRay(vec2 pixel, vec2 size) {
  return normalize(envOffset(envScreen(pixel,size) * u_envSkyView) - u_envBack);
}
`,ox=`
uniform highp sampler2D u_envData;
vec4 envRow(int index) {
  return texelFetch(u_envData, ivec2(index & 63, index >> 6), 0);
}
`;function Fr(e=!1){return ix+ox+(e?"uniform highp sampler3D u_eFogField;uniform vec3 u_eFogMin,u_eFogExtent,u_eFogSize;vec3 eFogLight(vec3 p){vec3 uv=(clamp((p-u_eFogMin)/u_eFogExtent,vec3(0),vec3(1))*(u_eFogSize-1.0)+.5)/u_eFogSize;return texture(u_eFogField,uv).rgb;}":"")+`
uniform int u_envFogCount, u_envCardSize;
uniform vec4 u_envEntryPlane;
uniform int u_envPaletteFog, u_envPaletteStart, u_envPaletteCard;
vec3 envPalette(vec3 base, int index, vec4 signals) {
  if (index < 0) return base;
  vec4 field = envRow(index);
  if (field.x < 0.5) return base;
  vec4 transfer = envRow(index+1);
  float value = clamp((signals[int(field.y)]-field.z)/field.w,0.0,1.0);
  int first = int(transfer.x), count = int(transfer.y);
  if (field.x < 1.5) {
    for (int i=32; i>=0; i--) {
      if (i >= count) continue;
      vec4 stop = envRow(first+i);
      if (value >= stop.w) return mix(base,stop.rgb,transfer.z);
    }
    return base;
  }
  return mix(base,envRow(first+int(floor(value*float(count-1)+0.5))).rgb,transfer.z);
}
uniform highp sampler2D u_envCard, u_envCloudLight;
uniform float u_envBands, u_envCloudHardness;
float envBand(float value) {
  return u_envBands > 1.0 ? floor(clamp(value,0.0,1.0)*(u_envBands-1.0)+0.5)/(u_envBands-1.0) : value;
}
uniform vec4 u_envCardFrame, u_envCloudStyle, u_envCloudDomain, u_envCloudHeight;
uniform vec3 u_envCardRight, u_envCardUp, u_envCardNormal, u_envCloudRGB, u_envCloudSun, u_envCloudLightRGB;

bool envSlab(inout vec2 hit, float pos, float dir, float lo, float hi) {
  if (abs(dir) < 1e-10) return pos > lo && pos < hi;
  vec2 a = (vec2(lo,hi) - pos) / dir;
  hit = vec2(max(hit.x,min(a.x,a.y)),min(hit.y,max(a.x,a.y)));
  return hit.y > hit.x;
}
bool envRadial(inout vec2 hit, float a, float b, float c) {
  if (a < 1e-10) return c < 0.0;
  float delta = b*b - a*c;
  if (delta <= 0.0) return false;
  float r = sqrt(delta);
  hit = vec2(max(hit.x,(-b-r)/a),min(hit.y,(-b+r)/a));
  return hit.y > hit.x;
}
bool envFogInterval(vec3 origin, vec3 ray, vec2 span, int index, out vec2 hit) {
  vec4 first = envRow(index), second = envRow(index+1), range = envRow(index+3);
  hit = vec2(max(range.x,span.x),min(range.y,span.y));
  if (hit.y <= hit.x) return false;
  if (first.w < 0.5) return envSlab(hit,origin.y,ray.y,first.y,second.y);
  if (first.w < 1.5) return envSlab(hit,origin.x,ray.x,first.x,second.x) &&
    envSlab(hit,origin.y,ray.y,first.y,second.y) && envSlab(hit,origin.z,ray.z,first.z,second.z);
  vec3 offset = origin-first.xyz;
  if (first.w < 2.5) return envRadial(hit,1.0,dot(offset,ray),dot(offset,offset)-range.z*range.z);
  float p = dot(offset,second.xyz), d = dot(ray,second.xyz);
  return envSlab(hit,p,d,0.0,second.w) &&
    envRadial(hit,1.0-d*d,dot(offset,ray)-p*d,dot(offset,offset)-p*p-range.z*range.z);
}
vec4 envFog(vec3 origin, vec3 ray, vec2 span, float setback) {
  const int budget = 32;
  vec2 events[budget];
  int n = 0;
  for (int i=0; i<16; i++) {
    if (i >= u_envFogCount) break;
    vec2 hit;
    if (envFogInterval(origin,ray,span,4*i,hit)) {
      events[n++] = vec2(hit.x,float(i+1));
      events[n++] = vec2(hit.y,-float(i+1));
    }
  }
  for (int i=1; i<budget; i++) {
    if (i >= n) break;
    vec2 value = events[i];
    int j = i;
    for (; j>0; j--) {
      if (events[j-1].x <= value.x) break;
      events[j] = events[j-1];
    }
    events[j] = value;
  }
  vec4 result = vec4(0,0,0,1), medium = vec4(0);
  ${e?"vec3 luminous=vec3(0);":""}
  float last = 0.0;
  int fieldMask = 0;
  float rateFloor = n > 0 ? (events[n-1].x-events[0].x)/64.0 : 0.0;
  for (int i=0; i<budget; i++) {
    if (i >= n) break;
    vec2 event = events[i];
    if (medium.a > 1e-10 && event.x > last) {
      if (fieldMask != 0) {
        float stepSize = event.x-last;
        for (int v=0; v<16; v++) {
          if ((fieldMask & (1 << v)) != 0) stepSize = min(stepSize,envRow(u_envPaletteStart+v*2+1).w);
        }
        stepSize = max(stepSize, max(rateFloor,1e-5));
        for (int j=0; j<64; j++) {
          float from = last+float(j)*stepSize;
          if (from >= event.x) break;
          float distance = min(stepSize,event.x-from), depth = from+distance*0.5;
          vec3 point = origin+ray*depth, color = medium.rgb;
          ${e?"vec3 litColor=luminous;":""}
          for (int v=0; v<16; v++) {
            if ((fieldMask & (1 << v)) == 0) continue;
            vec4 source = envRow(v*4+2);
            vec3 tint = envPalette(source.rgb,u_envPaletteStart+v*2,vec4(max(0.0,depth-setback),point.y,0.0,0.0));
            vec3 change = (tint-source.rgb)*source.a;
            color += change;
            ${e?"if(envRow(v*4+3).w>.5)litColor+=change;":""}
          }
          ${e?"if(dot(litColor,vec3(1))>0.0)color+=litColor*(eFogLight(point)-1.0);":""}
          float alpha = 1.0-exp(-medium.a*distance);
          result.rgb += result.a*alpha*color/medium.a;
          result.a *= 1.0-alpha;
        }
      } else {
      ${e?`if(dot(luminous,vec3(1))>0.0){
        float ds=(event.x-last)/4.0,alpha=1.0-exp(-medium.a*ds);
        for(int j=0;j<4;j++){vec3 p=origin+ray*(last+(float(j)+.5)*ds);vec3 light=eFogLight(p);
          result.rgb+=result.a*alpha*(medium.rgb-luminous+luminous*light)/medium.a;result.a*=1.0-alpha;}
      }else{`:""}
      float alpha = 1.0-exp(-medium.a*(event.x-last));
      result.rgb += result.a * alpha * medium.rgb / medium.a;
      result.a *= 1.0-alpha;
      ${e?"}":""}
      }
    }
    int volumeIndex = int(abs(event.y))-1;
    if (u_envPaletteFog != 0 && envRow(u_envPaletteStart+volumeIndex*2).x > 0.5) {
      int bit = 1 << volumeIndex;
      if (event.y > 0.0) fieldMask |= bit;
      else fieldMask &= ~bit;
    }
    vec4 volume = envRow(4*volumeIndex+2);
    medium += sign(event.y)*vec4(volume.rgb*volume.a,volume.a);
    ${e?"if(envRow(4*(int(abs(event.y))-1)+3).w>.5)luminous+=sign(event.y)*volume.rgb*volume.a;":""}
    last = event.x;
  }
  if (u_envBands > 1.0 && result.a < 1.0) {
    float alpha = 1.0-result.a, styled = envBand(alpha);
    result = vec4(result.rgb*(styled/alpha),1.0-styled);
  }
  return result;
}
vec3 envCardTexel(ivec2 p) {
  if (any(lessThan(p,ivec2(0))) || any(greaterThanEqual(p,ivec2(u_envCardSize)))) return vec3(0);
  return texelFetch(u_envCard,p,0).rgb;
}
float envLightTexel(ivec2 p) {
  if (any(lessThan(p,ivec2(0))) || any(greaterThanEqual(p,textureSize(u_envCloudLight,0)))) return 0.0;
  return texelFetch(u_envCloudLight,p,0).r;
}
float envCone(vec2 point) {
  vec2 xy = (point-u_envCloudDomain.xy)/u_envCloudDomain.zw - 0.5;
  ivec2 p = ivec2(floor(xy));
  vec2 f = fract(xy);
  return mix(mix(envLightTexel(p),envLightTexel(p+ivec2(1,0)),f.x),
    mix(envLightTexel(p+ivec2(0,1)),envLightTexel(p+ivec2(1)),f.x),f.y);
}
vec4 envCard(vec3 origin, vec3 ray, float start, float stop) {
  if (u_envCardSize == 0) return vec4(0,0,0,1);
  float d = -dot(ray,u_envCardNormal);
  if (d <= 1e-8) return vec4(0,0,0,1);
  vec3 delta = u_envCardFrame.xyz-origin;
  float plane = -dot(delta,u_envCardNormal)/d;
  vec3 point = plane*ray-delta;
  vec2 uv = (0.5 + 0.5*vec2(dot(point,u_envCardRight),dot(point,u_envCardUp))/u_envCardFrame.w)*float(u_envCardSize)-0.5;
  ivec2 p = ivec2(floor(uv));
  vec2 f = fract(uv);
  vec3 texel = mix(mix(envCardTexel(p),envCardTexel(p+ivec2(1,0)),f.x),
    mix(envCardTexel(p+ivec2(0,1)),envCardTexel(p+ivec2(1)),f.x),f.y);
  if (texel.x <= 0.0) return vec4(0,0,0,1);
  vec2 span = plane + texel.yz/(texel.x*d);
  vec2 clip = vec2(max(start,span.x),min(stop,span.y));
  if (clip.y <= clip.x) return vec4(0,0,0,1);
  float mass = texel.x*(clip.y-clip.x)/((span.y-span.x)*d);
  float coverage = 1.0-exp(-mass), hardness = u_envCloudHardness;
  if (hardness > 0.5) coverage = clamp(0.5+(coverage-0.5)*(1.0+(hardness-0.5)*13.0),0.0,1.0);
  else if (hardness < 0.5) coverage = mix(coverage,acos(1.0-2.0*coverage)/3.14159265359,1.0-2.0*hardness);
  float alpha = u_envCloudHeight.z*coverage;
  vec3 at = origin + ray * (0.5*(clip.x+clip.y));
  float brightness = 0.0, density = coverage;
  if (u_envCloudHeight.w > 0.0) {
    float y = clamp((at.y-u_envCloudHeight.x)/u_envCloudHeight.y,0.0,1.0);
    density = envCone(at.xz);
    float rim = pow(max(0.0,dot(u_envCloudSun,ray)),12.0);
    float up = envCone(at.xz+u_envCloudSun.xz*u_envCloudHeight.w);
    float relief = clamp(0.52 + 1.45*(density-up),0.0,1.0);
    float light = clamp(u_envCloudStyle.x + u_envCloudStyle.w *
      (u_envCloudStyle.y*(0.24+0.76*relief)*(0.48+0.52*y)+u_envCloudStyle.z*rim),0.0,1.0);
    brightness = light*(0.49+0.51*exp(-mass*0.58));
  }
  vec3 color = envPalette(u_envCloudRGB,u_envPaletteCard,vec4(0.0,at.y,density,brightness));
  color = mix(color,u_envCloudLightRGB,brightness);
  return vec4(alpha*color,1.0-alpha);
}
vec3 envMedia(vec3 color, vec2 pixel, vec2 size, float axialDepth) {
  if (u_envFogCount == 0 && u_envCardSize == 0) return color;
  bool ortho = u_envCamera.z > 0.5;
  vec2 screen = envScreen(pixel,size) * u_envCamera.xy;
  vec3 offset = envOffset(screen);
  float axial = ortho ? 1.0 : inversesqrt(1.0+dot(screen,screen));
  vec3 origin = ortho ? u_envEye+offset : u_envEye;
  vec3 ray = ortho ? -u_envBack : (offset-u_envBack)*axial;
  vec2 span = vec2(0.0, min(axialDepth,u_envHorizon)/axial);
  float side = dot(u_envEntryPlane,vec4(origin,1.0));
  float towards = dot(u_envEntryPlane.xyz,ray);
  if (towards > 1e-7) span.x = max(span.x,-side/towards);
  else if (towards < -1e-7) span.y = min(span.y,-side/towards);
  else if (side < 0.0) return color;
  if (span.x >= span.y) return color;
  if (u_envCardSize > 0) {
    vec4 card = envCard(origin,ray,max(span.x,u_envCamera.w),span.y);
    color = card.rgb + card.a*color;
  }
  if (u_envFogCount > 0) {
    vec4 fog = envFog(origin,ray,span,u_envCamera.w/axial);
    color = fog.rgb + fog.a*color;
  }
  return color;
}
`}var sx=Fr(),Ru=`
uniform int u_envHasSky, u_envSkySplats, u_envSkyStart, u_envBackdropSampled;
uniform highp sampler2D u_envBackdrop;
uniform vec3 u_envBackground, u_envZenith, u_envSkyHorizon, u_envGround, u_envSun, u_envSunRGB;
uniform vec3 u_envSunParams;
vec3 envBackdrop(vec2 pixel, vec2 size) {
  if (u_envBackdropSampled == 1) {
    vec2 pos = pixel * vec2(textureSize(u_envBackdrop,0)) / size;
    return texelFetch(u_envBackdrop,ivec2(pos),0).rgb;
  }
  if (u_envHasSky == 0) return u_envBackground;
  vec3 ray = envSkyRay(pixel,size);
  float y = ray.y, angle = dot(ray,u_envSun);
  float fade = envBand(y > 0.0 ? sqrt(y) : clamp(-y*3.0,0.0,1.0));
  float disk = y >= 0.0 ? 0.92*clamp((angle-u_envSunParams.x)/max(1e-8,u_envSunParams.y-u_envSunParams.x),0.0,1.0) : 0.0;
  float glow = angle > 0.0 && y >= 0.0 ? 0.22*exp(-19.0*(1.0-angle)) : 0.0;
  vec3 color = mix(mix(u_envSkyHorizon,y > 0.0 ? u_envZenith : u_envGround,fade),u_envSunRGB,
    clamp((disk+glow)*u_envSunParams.z,0.0,1.0));
  for (int i=0; i<u_envSkySplats; i++) {
    int at = u_envSkyStart + i*4;
    vec4 n = envRow(at), r = envRow(at+1), u = envRow(at+2), s = envRow(at+3);
    float z = dot(ray,n.xyz);
    if (z <= 0.0) continue;
    vec2 q = vec2(dot(ray,r.xyz),dot(ray,u.xyz))/(z*vec2(r.w,u.w));
    float d = dot(q,q);
    if (d < 9.0) color = mix(color,s.rgb,n.w*exp(-0.5*d));
  }
  return color;
}
`,Y1=sx+Ru,b0=(e=!1)=>Fr(e)+Ru,g0=(e,t=!1)=>`#version 300 es
precision highp float; precision highp int;
${Fr(t)+Ru}
uniform vec2 u_envViewport;
layout(location=0) out vec4 scene;
layout(location=1) out vec4 depth;
${e?"layout(location=2) out vec4 back; layout(location=3) out vec4 through;":""}
void main() {
  scene = vec4(envMedia(envBackdrop(gl_FragCoord.xy,u_envViewport),gl_FragCoord.xy,u_envViewport,u_envHorizon),1);
  depth = vec4(1,0,0,1);
  ${e?"back = scene; through = vec4(1);":""}
}`;var ka=(e,t,r)=>`
${e?"#define WATER_AIR_POCKETS":""}
uniform highp sampler2D u_waterData;
uniform int u_waterCount;
${t?"#define WATER_LAYERED":""}
${r?"#define WATER_ATLAS":""}
#if defined(WATER_LAYERED) || defined(WATER_ATLAS)
precision highp int;
#endif
#ifdef WATER_ATLAS
uniform int u_waterNodeCount, u_waterBodyBase, u_waterStyleBase;
vec4 waterTexel(int i) {
  int width = textureSize(u_waterData, 0).x;
  return texelFetch(u_waterData, ivec2(i % width, i / width), 0);
}
#else
#ifdef WATER_LAYERED
uniform int u_waterSpanMode[8];
#endif
uniform vec4 u_waterMin[8], u_waterMax[8], u_waterGrid[8];
uniform vec4 u_waterTint[8], u_waterLoss[8], u_waterHighlight[8];
#endif

struct WaterStyle {
  vec4 tint, loss, highlight;
  int index;
  #ifdef WATER_ATLAS
  vec4 deep, sediment, depth;
  #else
  float refraction;
  #endif
};
WaterStyle readWaterStyle(int i) {
  #ifdef WATER_ATLAS
  int at = u_waterStyleBase + i * 6;
  return WaterStyle(waterTexel(at), waterTexel(at + 1), waterTexel(at + 2), i,
    waterTexel(at + 3), waterTexel(at + 4), waterTexel(at + 5));
  #else
  return WaterStyle(u_waterTint[i], u_waterLoss[i], u_waterHighlight[i], i, u_waterMax[i].w);
  #endif
}
uniform mat4 u_waterView;
uniform vec3 u_waterEye;
uniform vec3 u_waterCamera;
uniform vec4 u_arrivalPlane;
uniform float u_waterTime, u_waterWindGain;

// Captures reuse the same body/style index in the column and atlas layouts.
uniform sampler2D u_waterReflections;
uniform int u_waterReflectionBase, u_waterReflectionCount, u_waterReflectionProxyBase;
uniform bool u_waterProxyOn;
uniform float u_waterProxySetback;
uniform vec3 u_waterProxyGround,u_waterProxyHorizon,u_waterProxySky;
uniform vec4 u_waterReflectionActive, u_waterReflectionHeights;
uniform vec2 u_waterReflectionGrid, u_waterReflectionViewport;
uniform mat4 u_waterProjection;
uniform bool u_waterReflectionDetailOn;
vec4 waterReflectionBinding(int index, int width) {
  return texelFetch(u_waterData,ivec2(index % width,index / width),0);
}
vec3 waterReflectionTap(vec2 uv, vec2 tile, vec2 edge) {
  return textureLod(u_waterReflections,(tile+clamp(uv,edge,1.0-edge))/u_waterReflectionGrid,0.0).rgb;
}
vec3 waterReflectionDetail(vec4 shape, vec4 fade, float blur, vec3 view, vec2 uv, vec2 shift, vec2 wave, vec2 tile, vec2 edge) {
  float farWeight = fade.y > fade.x ? smoothstep(fade.x,fade.y,-view.z) : 0.0;
  float core = shape.x*(1.0-farWeight), tail = (1.0-shape.x)*(1.0-farWeight);
  vec3 result = vec3(0.0);
  if (core > 0.0) result += core*waterReflectionTap(uv,tile,edge);
  if (tail > 0.0) {
    vec2 crest = shape.w > 0.5 && length(wave)>1e-8 ? normalize(vec2(wave.y,-wave.x)) : vec2(1.0,0.0);
    float c = cos(fade.w), s = sin(fade.w);
    vec2 turned = vec2(c*crest.x+s*crest.y,c*crest.y-s*crest.x);
    vec3 axis = mat3(u_waterView)*vec3(turned.x,0.0,turned.y);
    vec2 u = axis.xy;
    if (u_waterCamera.z < 0.5) u += view.xy / max(1e-8,-view.z)*axis.z;
    u = length(u)>1e-8 ? normalize(u) : vec2(1.0,0.0);
    vec2 along = u*length(vec2(shape.y,blur))/u_waterReflectionViewport;
    vec2 across = vec2(-u.y,u.x)*length(vec2(shape.z,blur))/u_waterReflectionViewport;
    vec2 p = uv+shift;
    result += tail*(
      waterReflectionTap(p,tile,edge)*0.32+
      (waterReflectionTap(p-along,tile,edge)+waterReflectionTap(p+along,tile,edge))*0.17+
      (waterReflectionTap(p-along*0.5,tile,edge)+waterReflectionTap(p+along*0.5,tile,edge))*0.12+
      (waterReflectionTap(p-across,tile,edge)+waterReflectionTap(p+across,tile,edge))*0.05);
  }
  if (farWeight > 0.0) {
    float cell=fade.z;
    if (cell <= 1.0) result += farWeight*waterReflectionTap(uv,tile,edge);
    else {
      vec2 center=(floor(uv*u_waterReflectionViewport/cell)+0.5)*cell/u_waterReflectionViewport;
      vec2 size=0.5/edge;
      float lod=log2(max(1.0,min(cell*min(size.x/u_waterReflectionViewport.x,size.y/u_waterReflectionViewport.y),
        min(size.x,size.y)*0.25)));
      // Leave room for the coarser mip as well as the finer sample beside an atlas boundary.
      vec2 margin=min(vec2(0.5),edge*exp2(ceil(lod)+1.0));
      vec2 at=(tile+clamp(center,margin,1.0-margin))/u_waterReflectionGrid;
      result += farWeight*textureLod(u_waterReflections,at,lod).rgb;
    }
  }
  return result;
}
vec3 waterReflectedColor(WaterStyle style, vec3 p, vec3 ray, vec2 ripple) {
  bool useProxy=u_waterProxyOn && u_waterReflectionProxyBase>0;
  if(u_waterReflectionCount==0 && !useProxy)return style.highlight.rgb;
  int width=textureSize(u_waterData,0).x;
  vec4 proxy=useProxy?waterReflectionBinding(u_waterReflectionProxyBase+style.index,width):vec4(0);
  useProxy=proxy.w>0.0;
  if(u_waterReflectionCount==0 && !useProxy)return style.highlight.rgb;
  vec4 binding=waterReflectionBinding(u_waterReflectionBase+style.index,width);
  vec4 view=u_waterView*vec4(p,1.0);
  vec3 fallback=vec3(1);
  float weight=1.0;
  if(useProxy){
    float depth=-view.z-u_waterProxySetback;
    weight=proxy.z*(proxy.x<0.0?1.0:proxy.x==proxy.y?float(depth<=proxy.x):1.0-smoothstep(proxy.x,proxy.y,depth));
    vec3 wave=normalize(vec3(ripple.x*binding.y*.004,1.0,ripple.y*binding.y*.004));
    float height=reflect(ray,wave).y;
    fallback=mix(u_waterProxyHorizon,height<0.0?u_waterProxyGround:u_waterProxySky,smoothstep(0.0,1.0,abs(height)));
  }
  int slot=int(binding.x)-1;
  if(weight<=1e-6 || u_waterReflectionCount==0 || slot<0 || u_waterReflectionActive[slot]==0.0 ||
     abs(p.y-u_waterReflectionHeights[slot])>.002)return fallback*style.highlight.rgb;
  vec4 clip=u_waterProjection*view;
  vec2 uv=clip.xy/clip.w*.5+.5;
  vec2 normal=(mat3(u_waterView)*vec3(ripple.x,0.0,ripple.y)).xy;
  vec2 shift=binding.y*normal/u_waterReflectionViewport;
  vec2 tile=vec2(slot%2,slot/2), size=vec2(textureSize(u_waterReflections,0))/u_waterReflectionGrid;
  vec2 edge=.5/size;
  vec3 reflected;
  if(u_waterReflectionDetailOn && binding.w>0.0){
    int detail=int(binding.w);
    reflected=waterReflectionDetail(waterReflectionBinding(detail,width),waterReflectionBinding(detail+1,width),
      binding.z,view.xyz,uv,shift,ripple,tile,edge);
  }else{
    uv+=shift;
    reflected=waterReflectionTap(uv,tile,edge);
    if(binding.z>0.0){
      vec2 blur=binding.z/u_waterReflectionViewport;
      reflected*=.4;
      reflected+=waterReflectionTap(uv+vec2(blur.x,0),tile,edge)*.15;
      reflected+=waterReflectionTap(uv-vec2(blur.x,0),tile,edge)*.15;
      reflected+=waterReflectionTap(uv+vec2(0,blur.y),tile,edge)*.15;
      reflected+=waterReflectionTap(uv-vec2(0,blur.y),tile,edge)*.15;
    }
  }
  return mix(fallback,reflected,weight)*style.highlight.rgb;
}

bool waterSlab(inout vec2 interval, float p, float d, float low, float high) {
  if (abs(d) < 1e-8) return p >= low && p < high;
  vec2 times = (vec2(low, high) - p) / d;
  interval = vec2(max(interval.x, min(times.x, times.y)), min(interval.y, max(times.x, times.y)));
  return interval.x < interval.y;
}

#ifdef WATER_AIR_POCKETS
uniform int u_waterAirCount;
uniform vec4 u_waterAirMin[8], u_waterAirMax[8];

bool airSlab(inout vec2 interval, float p, float d, float low, float high) {
  if (abs(d) < 1e-8) return p > low && p < high;
  return waterSlab(interval, p, d, low, high);
}

bool inAir(float t, vec2 air[8], int count) {
  for (int i = 0; i < 8; i++) {
    if (i >= count || air[i].x > t) break;
    if (t < air[i].y) return true;
  }
  return false;
}

float wetLength(vec2 wet, vec2 air[8], int count) {
  float remaining = wet.y - wet.x;
  float cursor = wet.x;
  for (int i = 0; i < 8; i++) {
    if (i >= count || air[i].x >= wet.y) break;
    float a = max(cursor, air[i].x), b = min(wet.y, air[i].y);
    if (b > a) {
      remaining -= b - a;
      cursor = b;
    }
  }
  return max(0.0, remaining);
}
#endif

void waterSurface(int body, vec3 p, vec3 ray, vec4 column, WaterStyle style, inout vec3 light, inout vec3 through,
                  inout vec3 mark) {
  vec4 highlight = style.highlight;
  vec2 flow = clamp(column.zw, vec2(-4.0), vec2(4.0));
  vec2 position = p.xz - flow * (u_waterTime * 0.25);
  vec2 phase = vec2(dot(position, vec2(3.1, 1.9)), dot(position, vec2(-1.7, 4.4))) +
    u_waterTime * vec2(2.0, -1.6);
  vec2 ripple = sin(phase);
  float grazing = pow(max(0.0, 1.0 - abs(ray.y)), 3.0);
  float foam = (1.0 - smoothstep(0.05, 0.4, column.y - column.x)) *
    smoothstep(0.08, 0.73, (ripple.x + ripple.y) * 0.5) * style.tint.w;
  float reflection = highlight.w * (0.16 + 0.84 * grazing);
  if (highlight.w < 0.0) {
    float f0 = -1.0 - highlight.w;
    reflection = f0 > 0.0 ? f0 + (1.0 - f0) * pow(1.0 - abs(ray.y), 5.0) : 0.0;
  }
  float opacity = clamp(reflection + foam, 0.0, 1.0);
  light += through * mix(waterReflectedColor(style, p, ray, ripple * (1.0 + u_waterWindGain)), vec3(0.9, 0.98, 0.94), foam) * opacity;
  through *= 1.0 - opacity;
  #ifdef WATER_ATLAS
  float refraction = style.deep.w;
  #else
  float refraction = style.refraction;
  #endif
  if (mark.x == 0.0 && refraction > 0.0) {
    vec2 shift = round(ripple * refraction);
    mark = vec3(1.0, float(body) / 255.0, ((shift.x + 4.0) + 9.0 * (shift.y + 4.0)) / 255.0);
  }
}

void waterInterval(int body, vec3 eye, vec3 ray, float limit, float start, float end,
                   vec4 column, bool exposed, bool layered, WaterStyle style, vec2 depthBounds,
                   #ifdef WATER_AIR_POCKETS
                   vec2 air[8], int airCount,
                   #endif
                   inout vec3 light, inout vec3 through, inout vec3 mark,
                   inout float caustic, inout bool surfaceSeen) {
  vec2 wet = vec2(start, end);
  bool horizontal = abs(ray.y) < 1e-8;
  bool inside = (eye.y > column.x || (layered && eye.y == column.x)) && eye.y < column.y;
  if (horizontal ? inside : waterSlab(wet, eye.y, ray.y, column.x, column.y)) {
    float top = horizontal ? -1.0 : (column.y - eye.y) / ray.y;
    bool surface = exposed && (layered || !surfaceSeen) && top >= start && top <= end && top < limit;
    float endpointY = eye.y + ray.y * limit;
    bool endpoint = wet.y == limit && (!layered || (exposed && endpointY >= column.x && endpointY < column.y));
    float distance = wet.y - wet.x;
    #ifdef WATER_AIR_POCKETS
    surface = surface && !inAir(top, air, airCount);
    endpoint = endpoint && !inAir(limit, air, airCount);
    distance = wetLength(wet, air, airCount);
    #endif
    if (surface && ray.y < 0.0)
      waterSurface(body, eye + ray * top, ray, column, style, light, through, mark);
    vec3 transmission = exp(-style.loss.rgb * distance);
    vec3 tint = style.tint.rgb;
    #ifdef WATER_ATLAS
    vec3 center = eye + ray * ((wet.x + wet.y) * 0.5);
    float deep = smoothstep(style.depth.x, style.depth.y, depthBounds.y - center.y);
    tint = mix(tint, style.deep.rgb, deep);
    if (style.sediment.w > 0.0) {
      vec3 drift = vec3(column.z, 0.03, column.w) * u_waterTime;
      vec3 grainPoint = (center - drift) * style.depth.w;
      vec3 bucket = floor(grainPoint), offset = fract(grainPoint) - 0.5;
      float grain = fract(sin(dot(bucket, vec3(2.13, 3.71, 5.73))) * 17368.429);
      float fleck = 1.0 - smoothstep(0.01, 0.19, dot(offset, offset));
      float nearBed = exp(-max(0.0, center.y - depthBounds.x) / style.depth.z);
      float grains = style.sediment.w * (0.22 + 0.78 * fleck * smoothstep(0.65, 0.97, grain)) *
        nearBed * (1.0 - exp(-1.8 * distance));
      light += through * style.sediment.rgb * grains;
      through *= 1.0 - grains * 0.65;
    }
    #endif
    light += through * (1.0 - transmission) * tint;
    through *= transmission;
    if (surface && ray.y > 0.0)
      waterSurface(body, eye + ray * top, ray, column, style, light, through, mark);
    surfaceSeen = surfaceSeen || surface;
    if (endpoint) {
      vec3 p = eye + ray * limit;
      float depth = column.y - p.y;
      vec2 xz = p.xz - clamp(column.zw, vec2(-4.0), vec2(4.0)) * (u_waterTime * 0.17);
      float a = sin(dot(xz, vec2(7.1, 3.8)) + u_waterTime * 2.1);
      float b = sin(dot(xz, vec2(-5.2, 6.4)) - u_waterTime * 1.7);
      caustic = smoothstep(0.78, 0.98, abs(a * b)) * exp(-max(0.0, depth) * 1.2) * style.loss.w;
    }
  }
}

void waterColumns(int body, vec3 eye, vec3 ray, float limit,
                  #ifdef WATER_AIR_POCKETS
                  vec2 air[8], int airCount,
                  #endif
                  inout vec3 light, inout vec3 through,
                  inout vec3 mark, inout float caustic) {
  #ifdef WATER_ATLAS
  int at = u_waterBodyBase + body * 4;
  vec4 low = waterTexel(at), high = waterTexel(at + 1), grid = waterTexel(at + 2);
  int styleId = int(high.w);
  #ifdef WATER_LAYERED
  bool layered = waterTexel(at + 3).x > 0.5;
  #endif
  WaterStyle style = readWaterStyle(styleId);
  #else
  vec4 low = u_waterMin[body], high = u_waterMax[body], grid = u_waterGrid[body];
  #ifdef WATER_LAYERED
  bool layered = u_waterSpanMode[body] == 1;
  #endif
  WaterStyle style = readWaterStyle(body);
  #endif
  vec2 range = vec2(0.0, limit);
  if (!waterSlab(range, eye.x, ray.x, low.x, high.x) ||
      !waterSlab(range, eye.z, ray.z, low.z, high.z)) return;
  vec2 origin = (eye.xz - low.xz) / grid.xy, direction = ray.xz / grid.xy;
  if (abs(ray.x) < 1e-8) direction.x = 0.0;
  if (abs(ray.z) < 1e-8) direction.y = 0.0;
  vec2 crossing = origin + direction * range.x;
  ivec2 count = ivec2(grid.zw), stepCell = ivec2(sign(direction));
  ivec2 cell = ivec2(floor(crossing));
  if (stepCell.x < 0 && crossing.x == floor(crossing.x)) cell.x--;
  if (stepCell.y < 0 && crossing.y == floor(crossing.y)) cell.y--;
  cell = clamp(cell, ivec2(0), count - 1);
  vec2 face = vec2(cell) + max(vec2(stepCell), 0.0);
  vec2 next = vec2(direction.x == 0.0 ? 1e30 : (face.x - origin.x) / direction.x,
                   direction.y == 0.0 ? 1e30 : (face.y - origin.y) / direction.y);
  vec2 stride = vec2(direction.x == 0.0 ? 0.0 : abs(1.0 / direction.x),
                     direction.y == 0.0 ? 0.0 : abs(1.0 / direction.y));
  float start = range.x;
  bool surfaceSeen = false;
  for (int cellStep = 0; cellStep < 128; cellStep++) {
    float end = max(start, min(range.y, min(next.x, next.y)));
    #ifdef WATER_ATLAS
    vec4 column = waterTexel(int(low.w) + cell.y * count.x + cell.x);
    #else
    vec4 column = texelFetch(u_waterData, cell + ivec2(0, int(low.w)), 0);
    #endif
    if (end > start) {
      #ifdef WATER_LAYERED
      if (layered) {
        int first = int(column.x), length = int(column.y);
        for (int i = 0; i < 32; i++) {
          if (i >= length) break;
          int slot = ray.y < 0.0 ? length - 1 - i : i;
          #ifdef WATER_ATLAS
          int offset = first + slot * 2;
          vec4 span = waterTexel(offset), info = waterTexel(offset + 1);
          bool exposed = info.y > 0.5;
          WaterStyle localStyle = style;
          if (int(info.x) != styleId) localStyle = readWaterStyle(int(info.x));
          vec2 depthBounds = info.zw;
          #else
          int width = textureSize(u_waterData, 0).x, offset = first + slot;
          int flags = int(slot < 16 ? column.z : column.w);
          bool exposed = (flags & (1 << (slot % 16))) != 0;
          vec4 span = texelFetch(u_waterData, ivec2(offset % width, offset / width), 0);
          WaterStyle localStyle = style;
          vec2 depthBounds = span.xy;
          #endif
          waterInterval(body, eye, ray, limit, start, end, span, exposed, true, localStyle, depthBounds,
            #ifdef WATER_AIR_POCKETS
            air, airCount,
            #endif
            light, through, mark, caustic, surfaceSeen);
        }
      } else
      #endif
      if (column.y > column.x) waterInterval(body, eye, ray, limit, start, end, column, true, false, style, column.xy,
        #ifdef WATER_AIR_POCKETS
        air, airCount,
        #endif
        light, through, mark, caustic, surfaceSeen);
    }
    if (end >= range.y) break;
    bvec2 crossFace = lessThanEqual(next, vec2(end));
    if (crossFace.x) { cell.x += stepCell.x; next.x += stride.x; }
    if (crossFace.y) { cell.y += stepCell.y; next.y += stride.y; }
    if (any(lessThan(cell, ivec2(0))) || any(greaterThanEqual(cell, count))) break;
    start = end;
  }
}

vec3 waterPaint(vec3 color, vec2 pixel, vec2 size, float axial, out vec3 mark) {
  mark = vec3(0);
  if (u_waterCount == 0 || axial <= 0.0) return color;
  vec2 plane = (pixel * 2.0 / size - 1.0) * u_waterCamera.xy;
  bool ortho = u_waterCamera.z > 0.5;
  mat3 basis = transpose(mat3(u_waterView));
  vec3 eye = u_waterEye + (ortho ? basis * vec3(plane, 0.0) : vec3(0));
  vec3 direction = basis * vec3(ortho ? vec2(0) : plane, -1.0);
  float rayScale = length(direction);
  vec3 ray = direction / rayScale;
  float limit = axial * rayScale;
  float startSide = dot(u_arrivalPlane, vec4(eye, 1.0));
  if (startSide < 0.0) {
    float into = dot(u_arrivalPlane.xyz, ray);
    if (into <= 0.0) return color;
    float entrance = -startSide / into;
    if (entrance >= limit) return color;
    eye += ray * entrance;
    limit -= entrance;
  }
  #ifdef WATER_AIR_POCKETS
  vec2 air[8];
  int airCount = 0;
  for (int i = 0; i < 8; i++) {
    if (i >= u_waterAirCount) break;
    vec3 low = u_waterAirMin[i].xyz, high = u_waterAirMax[i].xyz;
    vec2 hit = vec2(0.0, 1e30);
    if (!airSlab(hit, eye.x, ray.x, low.x, high.x) || !airSlab(hit, eye.y, ray.y, low.y, high.y) ||
        !airSlab(hit, eye.z, ray.z, low.z, high.z) || hit.x >= limit) continue;
    int at = airCount;
    for (int j = 0; j < 8; j++) {
      if (at <= 0 || air[at - 1].x <= hit.x) break;
      air[at] = air[at - 1];
      at--;
    }
    air[at] = hit;
    airCount++;
  }
  #endif
  vec3 light = vec3(0), through = vec3(1);
  float caustic = 0.0;
  #ifdef WATER_ATLAS
  // Each hit uses a stackless BVH walk bounded by the next nearer entry.
  // Body interiors are disjoint, so its exit is the next search cursor.
  float cursor = 0.0;
  for (int j = 0; j < u_waterCount; j++) {
    int body = -1, node = 0;
    float first = limit, exit = limit;
    while (node < u_waterNodeCount) {
      vec4 low = waterTexel(node * 2), high = waterTexel(node * 2 + 1);
      vec2 hit = vec2(cursor, first);
      if (waterSlab(hit, eye.x, ray.x, low.x, high.x) &&
          waterSlab(hit, eye.y, ray.y, low.y, high.y) &&
          waterSlab(hit, eye.z, ray.z, low.z, high.z)) {
        if (high.w < 0.0) {
          node++;
          continue;
        }
        body = int(high.w);
        first = hit.x;
        // The search bound clips hit.y and must not clip the actual exit.
        vec2 extent = vec2(cursor, limit);
        waterSlab(extent, eye.x, ray.x, low.x, high.x);
        waterSlab(extent, eye.y, ray.y, low.y, high.y);
        waterSlab(extent, eye.z, ray.z, low.z, high.z);
        exit = extent.y;
      }
      node = int(low.w);
    }
    if (body < 0) break;
    waterColumns(body, eye, ray, limit,
      #ifdef WATER_AIR_POCKETS
      air, airCount,
      #endif
      light, through, mark, caustic);
    if (exit >= limit) break;
    cursor = exit;
  }
  #else
  float starts[8];
  for (int i = 0; i < 8; i++) {
    starts[i] = 1e30;
    if (i >= u_waterCount) break;
    vec3 low = u_waterMin[i].xyz, high = u_waterMax[i].xyz;
    vec2 hit = vec2(0.0, limit);
    if (waterSlab(hit, eye.x, ray.x, low.x, high.x) && waterSlab(hit, eye.y, ray.y, low.y, high.y) &&
        waterSlab(hit, eye.z, ray.z, low.z, high.z)) starts[i] = hit.x;
  }
  for (int j = 0; j < 8; j++) {
    int body = -1;
    float first = 1e30;
    for (int i = 0; i < 8; i++) {
      if (i >= u_waterCount) break;
      if (starts[i] < first) { body = i; first = starts[i]; }
    }
    if (body < 0) break;
    starts[body] = 1e30;
    waterColumns(body, eye, ray, limit,
      #ifdef WATER_AIR_POCKETS
      air, airCount,
      #endif
      light, through, mark, caustic);
  }
  #endif
  return light + through * mix(color, vec3(0.93, 1.0, 0.86), caustic);
}
`,hc=(e,t,r,a,i,n=!1)=>`#version 300 es
precision highp float;
${ka(e,t,r)}
uniform vec2 u_waterViewport;
uniform vec3 u_waterBackground;
${a?b0(n):""}
layout(location=0) out vec4 scene;
layout(location=1) out vec4 depth;
layout(location=2) out vec4 mask;
${i?"layout(location=3) out vec4 back; layout(location=4) out vec4 through;":""}
void main() {
  vec3 mark;
  vec3 source = ${a?"envBackdrop(gl_FragCoord.xy,u_waterViewport)":"u_waterBackground"};
  vec3 color = waterPaint(source,gl_FragCoord.xy,u_waterViewport,400.0,mark);
  ${a?"color = envMedia(color,gl_FragCoord.xy,u_waterViewport,u_envHorizon);":""}
  scene = vec4(color,1);
  depth = vec4(1, 0, 0, 1);
  mask = vec4(mark, 1);
  ${i?"back = scene; through = vec4(1);":""}
}`;var x0=`uniform int u_engravingRows,u_engravingSettings;
uniform vec3 u_engravingLight;
flat out vec4 v_engravingAnchor,v_engravingX,v_engravingY,v_engravingRestNormal;
flat out vec3 v_brushTangent;
vec4 engravingData(int texel){return texelFetch(u_data,ivec2(texel%2048,texel/2048),0);}
`,y0=`
 int eq=u_engravingRows*2048+a_index*4;
 vec4 ea=engravingData(eq),eb=engravingData(eq+1),ec=engravingData(eq+2),ed=engravingData(eq+3);
 int slot=(kraw&(32|256|32768))!=0?0:int(ea.x);v_engravingAnchor=vec4(ea.yzw,float(slot));v_engravingX=vec4(0);v_engravingY=vec4(0);v_engravingRestNormal=vec4(0,1,0,fogk);v_brushTangent=vec3(0.);
 if(slot>0){
  vec3 ru=eb.xyz,rv=ec.xyz,lu=vec3(eb.w,ec.w,ed.x),lv=ed.yzw;
  vec3 wu=FM*lu*sc,wv=FM*lv*sc;vec2 pu=(T*wu).xy,pv=(T*wv).xy;float area=pu.x*pv.y-pu.y*pv.x;
  if(abs(area)>1e-10&&length(cross(wu,wv))>1e-10){
   v_engravingX.xyz=(ru*pv.y-rv*pu.y)/area;v_engravingY.xyz=(-ru*pv.x+rv*pu.x)/area;
   int at=u_engravingSettings*2048+(slot-1)*9;vec4 info=engravingData(at),settings=engravingData(at+1),paper=engravingData(at+3),axis=engravingData(at+5);
   float footprint=max(length(v_engravingX.xyz),length(v_engravingY.xyz));
   vec3 normal=normalize(cross(ru,rv));
   if(info.x==0.){
    v_engravingRestNormal.xyz=normal;
    v_brushTangent=normalize(ru);
    v_engravingX.w=footprint*u_materialGridScale;
   }else{
    v_engravingRestNormal.xyz=normal;
    v_engravingX.w=clamp(log2(max(1e-8,footprint*info.y/settings.x))+axis.w,0.,3.);
   }
   v_engravingY.w=1.-clamp(paper.w+(1.-paper.w)*max(0.,dot(normalize(cross(wu,wv)),normalize(u_engravingLight))),0.,1.);
  }else v_engravingAnchor.w=0.;
 }
`,_0=`vec4 engravingFetch(int texel){return texelFetch(ENGRAVING_TABLE,ivec2(texel%2048,texel/2048),0);}
vec4 screenPrintFetch(int texel){return engravingFetch(texel);}
/*SCREEN_PRINT*/
vec4 engravingSetting(int slot,int row){return engravingFetch(u_engravingSettings*2048+(slot-1)*9+row);}
vec4 engravingTile(int start,int n,int group,vec2 uv){
 vec2 q=fract(uv)*float(n)-.5;ivec2 at=ivec2(floor(q));vec2 f=fract(q);
 ivec2 a=(at+ivec2(n))%n,b=(at+ivec2(n+1))%n;int page=group*n*n;
 return mix(mix(engravingFetch(start+page+a.y*n+a.x),engravingFetch(start+page+a.y*n+b.x),f.x),mix(engravingFetch(start+page+b.y*n+a.x),engravingFetch(start+page+b.y*n+b.x),f.x),f.y);
}
float engravingMip(int start,int n,int mip,float tone,vec2 uv){
 int offset=0;for(int i=0;i<2;i++){if(i>=mip)break;offset+=2*n*n;n/=2;}
 int lo=int(floor(tone)),hi=min(7,lo+1),a=lo/4,b=hi/4;
 vec4 p=engravingTile(start+offset,n,a,uv),q=a==b?p:engravingTile(start+offset,n,b,uv);
 return mix(p[lo%4],q[hi%4],fract(tone));
}
float engravingMap(vec4 info,vec2 uv,float tone,float lod){
 int lo=min(2,int(floor(lod))),hi=min(2,lo+1),start=int(info.x)*2048;
 float first=engravingMip(start,int(info.y),lo,tone,uv);
 return lo==hi?first:mix(first,engravingMip(start,int(info.y),hi,tone,uv),fract(min(lod,2.)));
}
uint brushHash(ivec3 p,uint seed){
 uvec3 q=uvec3(p);
 uint n=(q.x*0x8da6b343u)^(q.y*0xd8163841u)^(q.z*0xcb1ab31fu)^seed;
 n=(n^(n>>16u))*0x7feb352du;
 n=(n^(n>>15u))*0x846ca68bu;
 return n^(n>>16u);
}
float brushByte(uint code,uint shift){return float((code>>shift)&255u)/255.;}
float brushPigment(vec3 q,uint seed){
 ivec3 cell=ivec3(floor(q));vec3 f=smoothstep(vec3(0.),vec3(1.),fract(q));
 float pigment=0.;
 for(int x=0;x<2;x++)for(int y=0;y<2;y++)for(int z=0;z<2;z++){
  ivec3 corner=ivec3(x,y,z);vec3 weight=mix(1.-f,f,vec3(corner));
  pigment+=weight.x*weight.y*weight.z*brushByte(brushHash(cell+corner,seed),24u);
 }
 return pigment;
}
float brushDetail(vec3 q,float width,uint seed,vec3 n,vec3 u){
 ivec3 cell=ivec3(floor(q));vec3 f=fract(q),v=cross(n,u);
 float pigment=0.,total=0.;
 for(int x=0;x<2;x++)for(int y=0;y<2;y++)for(int z=0;z<2;z++){
  ivec3 corner=ivec3(x,y,z);uint h=brushHash(cell+corner,seed);
  vec3 variance=vec3(brushByte(h,0u),brushByte(h,8u),brushByte(h,16u));
  vec3 d=f-vec3(corner)-.12*(variance-.5);
  float along=dot(d,u)/(.68+.2*variance.y);
  if(abs(along)>=1.)continue;
  vec3 brush=vec3(along,dot(d,v)/(width*(.8+.4*variance.z)),dot(d,n)/.68);
  float weight=1.-smoothstep(.54,1.,dot(brush,brush));
  pigment+=weight*(brushByte(h,24u)-.5);total+=weight;
 }
 return pigment/max(1.,total);
}
float brushCoverage(vec3 q,uint seed,vec4 shape,float groupScale,float pixels,float tone,vec3 n,vec3 u){
 float groupSize=smoothstep(.65,1.8,pixels*groupScale),grain=smoothstep(shape.y,shape.z,2.*shape.x*pixels);
 if(groupSize*shape.w>0.)
  tone+=shape.w*groupSize*(smoothstep(.24,.76,brushPigment(q/groupScale,seed^0x9e3779b9u))-.5);
 if(grain>0.)tone+=grain*.9*brushDetail(q,shape.x,seed,n,u);
 return clamp(tone,0.,1.);
}
vec3 applyEngraving(int slot,vec3 rgb,vec3 point,vec3 normal,vec3 tangent,float footprint,
  float shade,float brushFootprint,float fogAmount,vec3 fogColor){
 if(slot<=0)return rgb;
 vec4 info=engravingSetting(slot,0),settings=engravingSetting(slot,1),ink=engravingSetting(slot,2),paper=engravingSetting(slot,3),origin=engravingSetting(slot,4);
 if(ink.w<=0.)return rgb;
 vec3 p=point-origin.xyz;
 vec3 litRGB=fogAmount<.999?clamp((rgb-fogColor*fogAmount)/(1.-fogAmount),0.,1.):rgb;
 vec3 w=pow(abs(normal),vec3(8));w/=max(1e-8,w.x+w.y+w.z);
 if(info.x<0.){
  if(!u_screenPrintOn)return rgb;
  int start=int(-info.x)*2048;vec3 printed=vec3(0.);
  if(info.y>.5)printed=screenPrintShade(start,vec2(0.),litRGB,footprint,1.-shade);
  else if(info.z>2.5){if(w.x>.001)printed+=w.x*screenPrintShade(start,p.yz,litRGB,footprint,1.-shade);if(w.y>.001)printed+=w.y*screenPrintShade(start,p.zx,litRGB,footprint,1.-shade);if(w.z>.001)printed+=w.z*screenPrintShade(start,p.xy,litRGB,footprint,1.-shade);}
  else{vec3 along=engravingSetting(slot,5).xyz,across=engravingSetting(slot,6).xyz;float x=dot(p,along),y=dot(p,across),z=dot(p,cross(along,across));vec2 uv=vec2(x,y);if(info.z>.5)uv=vec2(atan(z,x)*origin.w,info.z>1.5?atan(y,length(vec2(x,z)))*origin.w:y);printed=screenPrintShade(start,uv,litRGB,footprint,1.-shade);}
  return mix(printed,fogColor,fogAmount);
 }
 float lit=shade,lum=1.-clamp(dot(litRGB,vec3(.2126,.7152,.0722)),0.,1.);
 float darkness=info.w<.5?lit:info.w<1.5?lum:lit*.65+lum*.35;
 float tone=clamp(clamp((darkness-.5)*settings.z+.5+settings.w,0.,1.)*settings.y,0.,1.);
 if(info.x==0.){
  if(!u_brushworkOn)return rgb;
  uint seed=uint(info.y)|(uint(info.z)<<24u);
  float pixels=settings.x/max(1e-8,brushFootprint),groupScale=engravingSetting(slot,5).w;
  float coverage=brushCoverage(p/settings.x,seed,engravingSetting(slot,6),groupScale,pixels,tone,normal,tangent);
  return mix(rgb,mix(mix(paper.rgb,ink.rgb,coverage),fogColor,fogAmount),ink.w);
 }
 tone*=7.;float lod=clamp(log2(max(1e-8,footprint*info.y/settings.x))+engravingSetting(slot,5).w,0.,3.),coverage=0.;
 if(info.z>2.5){if(w.x>.001)coverage+=w.x*engravingMap(info,p.yz/settings.x,tone,lod);if(w.y>.001)coverage+=w.y*engravingMap(info,p.zx/settings.x,tone,lod);if(w.z>.001)coverage+=w.z*engravingMap(info,p.xy/settings.x,tone,lod);}
 else{vec3 along=engravingSetting(slot,5).xyz,across=engravingSetting(slot,6).xyz;float x=dot(p,along),y=dot(p,across),z=dot(p,cross(along,across));vec2 uv=vec2(x,y);if(info.z>.5)uv=vec2(atan(z,x)*origin.w,info.z>1.5?atan(y,length(vec2(x,z)))*origin.w:y);coverage=engravingMap(info,uv/settings.x,tone,lod);}
 if(lod>2.){int t=int(floor(tone));vec4 a=engravingSetting(slot,7),b=engravingSetting(slot,8);float m0=t<4?a[t]:b[t-4];int t1=min(7,t+1);float m1=t1<4?a[t1]:b[t1-4];coverage=mix(coverage,mix(m0,m1,fract(tone)),lod-2.);}
 return mix(rgb,mix(mix(paper.rgb,ink.rgb,coverage),fogColor,fogAmount),ink.w);
}
`,w0=`
uniform highp sampler2D u_data;uniform int u_engravingSettings;uniform vec3 u_engravingLight;uniform bool u_screenPrintOn,u_brushworkOn;
flat in vec4 v_engravingAnchor,v_engravingX,v_engravingY,v_engravingRestNormal;
flat in vec3 v_brushTangent;
#define v_engravingSlot int(v_engravingAnchor.w)
#define ENGRAVING_TABLE u_data
${_0}
vec3 engravingShade(vec3 rgb,vec2 offset){
  vec3 p=v_engravingAnchor.xyz+v_engravingX.xyz*offset.x+v_engravingY.xyz*offset.y;
  float footprint=max(length(v_engravingX.xyz),length(v_engravingY.xyz));
  return applyEngraving(v_engravingSlot,rgb,p,v_engravingRestNormal.xyz,v_brushTangent,footprint,v_engravingY.w,
    v_engravingX.w,clamp(v_engravingRestNormal.w,0.,1.),u_fog);
}
`;function mc(e){return`
uniform highp sampler2D u_engravingTex;uniform int u_engravingSettings;uniform vec3 u_engravingLight;uniform bool u_screenPrintOn,u_brushworkOn;
#define ENGRAVING_TABLE u_engravingTex
${_0.replace("/*SCREEN_PRINT*/",e??"vec3 screenPrintShade(int id,vec2 uv,vec3 rgb,float f,float lit){return rgb;}")}
vec3 surfaceEngraving(int slot,vec3 rgb,vec3 point,vec3 restNormal,vec3 tangent,vec3 normal,float footprint,
  float artScale,float fogAmount,vec3 fogColor){
  if(slot<=0)return rgb;
  float ambient=engravingSetting(slot,3).w;
  float shade=1.-clamp(ambient+(1.-ambient)*max(0.,dot(normal,normalize(u_engravingLight))),0.,1.);
  return applyEngraving(slot,rgb,point,restNormal,tangent,footprint,shade,footprint*artScale,fogAmount,fogColor);
}
`}var cx=`
const float farRay = 1e20;
bool clipRay(vec4 plane, vec3 origin, vec3 ray, inout vec2 interval) {
  float offset = dot(plane,vec4(origin,1)), slope = dot(plane.xyz,ray);
  if (abs(slope) < 1e-8) return offset >= -1e-7;
  if (slope > 0.0) interval.x = max(interval.x,-offset/slope);
  else interval.y = min(interval.y,-offset/slope);
  return interval.x <= interval.y;
}
bool projectedCap(vec4 plane, vec3 point, vec3 origin, vec3 ray) {
  float facing = dot(plane.xyz,ray);
  return abs(facing) >= 1.0-1e-7 ||
    dot(plane,vec4(origin,1))-facing*dot(origin-point,ray) >= -1e-7;
}
float sphereEntry(vec3 center, vec3 ray, float radius, float near) {
  float at = dot(center,ray);
  vec3 offset = center-at*ray;
  float disc = radius*radius-dot(offset,offset);
  if (disc < 0.0) return farRay;
  float reach = sqrt(disc);
  return at+reach < near ? farRay : max(near,at-reach);
}
float capsuleEntry(vec3 start, vec3 ray, vec3 axis, float span, float radius, float near) {
  float shift = dot(start,axis), tilt = dot(ray,axis);
  float first = min(sphereEntry(start,ray,radius,near),sphereEntry(start+span*axis,ray,radius,near));
  if (first == near) return near;
  vec3 origin = start-shift*axis, direction = ray-tilt*axis;
  float a = dot(direction,direction), b = dot(origin,direction), c = dot(origin,origin)-radius*radius;
  float along = near*tilt-shift;
  if (along >= 0.0 && along <= span && a*near*near-2.0*b*near+c <= 0.0) return near;
  float disc = b*b-a*c;
  if (a > 1e-15 && disc >= 0.0) {
    float t = (b-sqrt(disc))/a;
    along = t*tilt-shift;
    if (t >= near && along >= 0.0 && along <= span) first = min(first,t);
  }
  return first;
}
float boxEntry(vec3 low, vec3 high, vec3 ray, float near) {
  float enter = near, leave = farRay;
  for (int k=0; k<3; k++) {
    if (abs(ray[k]) < 1e-8) {
      if (low[k] > 0.0 || high[k] < 0.0) return farRay;
    } else {
      float a = low[k]/ray[k], b = high[k]/ray[k];
      enter = max(enter,min(a,b)); leave = min(leave,max(a,b));
      if (enter > leave) return farRay;
    }
  }
  return enter;
}
float hardEntry(vec3 start, vec3 ray, vec3 along, float span, float radius, bool flattened, float near) {
  if (!flattened) return capsuleEntry(start,ray,along,span,radius,near);
  float halfWidth = 3.0*radius;
  vec3 low = start-vec3(0,halfWidth,0), high = start+vec3(0,halfWidth,0);
  float enter = boxEntry(low-vec3(0,0,radius),high+vec3(span,0,radius),ray,near);
  enter = min(enter,capsuleEntry(low,ray,along,span,radius,near));
  enter = min(enter,capsuleEntry(high,ray,along,span,radius,near));
  vec3 crossAxis = vec3(0,1,0);
  enter = min(enter,capsuleEntry(low,ray,crossAxis,2.0*halfWidth,radius,near));
  return min(enter,capsuleEntry(low+vec3(span,0,0),ray,crossAxis,2.0*halfWidth,radius,near));
}
float erfCurve(float x) {
  float t = 1.0/(1.0+.3275911*abs(x));
  float p = ((((1.061405429*t-1.453152027)*t+1.421413741)*t-.284496736)*t+.254829592)*t;
  return sign(x)*(1.0-p*exp(-x*x));
}
float primitive(float x) {
  float s = x*x;
  return (x*sqrt(max(0.0,1.0-s))*(33.0-26.0*s+8.0*s*s)+15.0*asin(x))/48.0;
}
// The result is optical mass and its representative station in world units.
vec2 integrated(vec3 start, vec3 tangent, float span, float radius, bool beta) {
  float transverse = length(tangent), reach = radius*(beta ? sqrt(6.0) : sqrt(2.0));
  if (transverse*span < 1e-4*reach) {
    float at = span*.5, q = dot(start+at*tangent,start+at*tangent)/(reach*reach);
    float profile = beta ? pow(max(0.0,1.0-q),2.5) : exp(-q);
    return vec2(profile*span/(beta ? reach*.9817477042 : radius*2.5066282746),at);
  }
  float center = -dot(start,tangent)/(transverse*transverse);
  vec3 delta = start+center*tangent;
  float q = dot(delta,delta)/(reach*reach), at = clamp(center,0.0,span);
  if (beta) {
    if (q >= 1.0) return vec2(0);
    float scale = transverse/(reach*sqrt(1.0-q));
    float lo = max(-1.0,-center*scale), hi = min(1.0,(span-center)*scale);
    return vec2(hi > lo ? pow(1.0-q,3.0)*(primitive(hi)-primitive(lo))/(transverse*.9817477042) : 0.0,at);
  }
  float lo = -center*transverse/reach, hi = (span-center)*transverse/reach;
  if (q > 12.96 || lo >= 4.0 || hi <= -4.0) return vec2(0);
  return vec2(exp(-q)*(erfCurve(hi)-erfCurve(lo))/(2.0*transverse),at);
}
const float circlePoints[7] = float[7](-.9491079123,-.7415311856,-.4058451514,0.0,.4058451514,.7415311856,.9491079123);
const float circleMass[7] = float[7](.1294849662,.2797053915,.3818300505,.4179591837,.3818300505,.2797053915,.1294849662);

uniform highp sampler2D u_curveSpans;
vec4 spanRow(int id, int field) {
  int texel = id*11+field;
  return texelFetch(u_curveSpans,ivec2(texel & 511,texel >> 9),0);
}
struct Hit { int row; float depth; float exitDepth; float alpha; float group; };
bool curveHit(int id, vec3 origin, vec3 ray, vec2 viewInterval, out Hit hit) {
  vec4 a = spanRow(id,0), b = spanRow(id,1), major = spanRow(id,2), minor = spanRow(id,3);
  vec4 capStart = spanRow(id,4), capEnd = spanRow(id,5), meta = spanRow(id,7);
  int mode = int(major.w);
  bool hard = (mode & 2) != 0, flattened = (mode & 8) != 0, beta = (mode & 1) != 0;
  if (hard) {
    if (!clipRay(capStart,origin,ray,viewInterval) || !clipRay(capEnd,origin,ray,viewInterval)) return false;
  } else if (!projectedCap(capStart,spanRow(id,8).xyz,origin,ray) || !projectedCap(capEnd,spanRow(id,9).xyz,origin,ray)) return false;
  vec3 from = a.xyz-origin, start = from, axis = b.xyz, along = axis, direction = ray;
  float axial = -ray.z, scale = 1.0;
  if ((mode & 4) != 0) {
    float blur = flattened ? .25 : 1.0;
    start = vec3(dot(axis,from),dot(major.xyz,from)/blur,dot(minor.xyz,from));
    direction = vec3(dot(axis,ray),dot(major.xyz,ray)/blur,dot(minor.xyz,ray));
    scale = length(direction);
    direction /= scale;
    along = vec3(1,0,0);
  }
  float depth, exitDepth, alpha;
  if (hard) {
    float pos = hardEntry(start,direction,along,b.w,a.w,flattened,viewInterval.x*scale)/scale;
    if (pos > viewInterval.y || pos >= farRay*.5) return false;
    float exit = -hardEntry(start,-direction,along,b.w,a.w,flattened,-farRay)/scale;
    depth = pos*axial;
    exitDepth = max(pos,min(exit,viewInterval.y))*axial;
    alpha = minor.w;
  } else {
    float offset = dot(start,direction), tilt = dot(along,direction);
    vec3 perpendicular = start-offset*direction, tangent = along-tilt*direction;
    float base = dot(from,ray), slope = dot(axis,ray);
    if (flattened) {
      float sum = 0.0, weighted = 0.0, lateral = dot(major.xyz,ray);
      for (int i=0; i<7; i++) {
        float shift = a.w*circlePoints[i], whitened = shift*4.0;
        vec3 off = vec3(0,whitened,0)-whitened*direction.y*direction;
        vec2 seg = integrated(perpendicular+off,tangent,b.w,a.w,beta);
        float mass = seg.x*circleMass[i];
        sum += mass;
        weighted += mass*(base+shift*lateral+seg.y*slope);
      }
      if (sum <= 0.0) return false;
      depth = weighted/sum;
      alpha = 1.0-exp(-meta.y*sum*(beta ? 35.0/(8.0*sqrt(6.0)) : 1.5957691216)/scale);
    } else {
      vec2 seg = integrated(perpendicular,tangent,b.w,a.w,beta);
      depth = base+seg.y*slope;
      alpha = 1.0-exp(-meta.y*seg.x/scale);
    }
    depth = max(depth,u_curveNear/axial);
    if (depth < viewInterval.x-1e-5 || depth > viewInterval.y) return false;
    depth *= axial;
    exitDepth = depth;
  }
  hit = Hit(id,depth,exitDepth,alpha,meta.x);
  return alpha >= 1e-5;
}`;function k0({tileSize:e,layers:t,mode:r,wet:a,layeredGlass:i,environment:n,section:s,spriteLOD:o,strandLOD:l,engraving:f,print:c,pbr:d}){let u=r==="owner",m=r==="mask",g=r==="anchors",p=r==="color";return`#version 300 es
precision highp float;
precision highp int;
uniform vec2 u_curveViewport,u_curveInvProjection,u_curveRange;
uniform vec4 u_curveEntry,u_curveCover;
uniform mat4 u_curveView,u_curveProjection;
uniform vec3 u_curveFog;
uniform vec2 u_curveFogRange;
uniform float u_curveNear,u_curveFar,u_curveSetback;
uniform bool u_curveOrtho,u_curveHasProxy,u_filterMatte;
uniform float u_curveArtScale;
uniform highp sampler2D u_curveTiles,u_curveSolid,u_curveProxy;
uniform int u_curveTileColumns;
${u?"uniform sampler2D u_curveOwner,u_curveOwnerMask;uniform bool u_historyOwner;":""}
${g?"uniform highp sampler2D u_curveBaseWorld,u_curveBaseRest;":""}
${p&&a?ka(a.airPockets,a.layered,a.atlas):""}
${p&&n?.media?Fr(n.lit):""}
${s??""}
${o??""}
${l??""}
${f?mc(c):""}
layout(location=0) out vec4 o_color;
${m?"":"layout(location=1) out vec4 o_depth;"}
${u||p&&a?"layout(location=2) out vec4 o_aux;":""}
${p&&i?`uniform sampler2D u_curveGlass;
layout(location=${a?3:2}) out vec4 o_back;
layout(location=${a?4:3}) out vec4 o_through;`:""}
${cx}
${d?d+`
float curveRadialEntry(vec3 start,vec3 ray,vec3 axis,float radius,float near){
  vec3 offset=start-axis*dot(start,axis), direction=ray-axis*dot(ray,axis);
  float a=dot(direction,direction),b=dot(offset,direction);
  float disc=b*b-a*(dot(offset,offset)-radius*radius);
  if(a<1e-20||disc<0.0)return farRay;
  float reach=sqrt(disc);
  return (b+reach)/a<near?farRay:max(near,(b-reach)/a);
}
vec3 curvePbrNormal(int id,vec3 origin,vec3 ray,float distance){
  vec4 a=spanRow(id,0),b=spanRow(id,1),major=spanRow(id,2),minor=spanRow(id,3);
  int mode=int(major.w);
  bool hard=(mode&2)!=0, elliptical=(mode&4)!=0, ribbon=(mode&8)!=0;
  float blur=ribbon?.25:1.0;
  vec3 axis=b.xyz,start=a.xyz-origin,direction=ray;
  if(elliptical){
    start=vec3(dot(axis,start),dot(major.xyz,start)/blur,dot(minor.xyz,start));
    direction=vec3(dot(axis,ray),dot(major.xyz,ray)/blur,dot(minor.xyz,ray));
    float scale=length(direction);
    direction/=scale;
    distance*=scale;
    axis=vec3(1,0,0);
  }
  float wing=ribbon?a.w*(1.0-blur)/blur:0.0;
  if(!hard){
    float near=u_curveNear/(-ray.z)*(elliptical?length(vec3(dot(b.xyz,ray),dot(major.xyz,ray)/blur,dot(minor.xyz,ray))):1.0);
    if(ribbon){
      float center=abs(direction.z)>1e-12?(start.z-sign(direction.z)*a.w)/direction.z:farRay;
      if(center<near||abs(direction.y*center-start.y)>wing)center=farRay;
      distance=min(center,min(curveRadialEntry(start-vec3(0,wing,0),direction,axis,a.w,near),
        curveRadialEntry(start+vec3(0,wing,0),direction,axis,a.w,near)));
    }else distance=curveRadialEntry(start,direction,axis,a.w,near);
    if(distance>=farRay*.5)return -ray;
  }
  vec3 offset=distance*direction-start;
  float along=dot(offset,axis);
  vec3 delta=offset-axis*(hard?clamp(along,0.0,b.w):along);
  if(ribbon)delta.y-=clamp(delta.y,-wing,wing);
  vec3 normal=elliptical?b.xyz*delta.x+major.xyz*delta.y/blur+minor.xyz*delta.z:delta;
  return pbrUnit(normal,-ray);
}
`:""}
${g||f?`
uniform highp sampler2D u_curveMarks;
vec4 curveMark(int id,int field){
  int at=id*6+field;return texelFetch(u_curveMarks,ivec2(at&511,at>>9),0);
}
void curveChart(int id,vec3 at,vec3 ray,out vec3 point,out vec3 localNormal,out vec3 normal,out float stretch){
  vec4 c=curveMark(id,0),a=curveMark(id,1),u=curveMark(id,2),p=curveMark(id,3),t=curveMark(id,4),r=curveMark(id,5);
  vec3 q=at-c.xyz,v=cross(a.xyz,u.xyz),s=cross(t.xyz,r.xyz);
  float along=dot(q,a.xyz),ratio=p.w/max(1e-8,c.w);
  point=p.xyz+t.xyz*(along*ratio)+a.w*(r.xyz*dot(q,u.xyz)+s*dot(q,v));
  vec3 radial=q-a.xyz*clamp(along,-c.w,c.w);
  if(dot(radial,radial)<1e-12)radial=-ray;
  radial=normalize(radial);
  localNormal=normalize(t.xyz*dot(radial,a.xyz)+r.xyz*dot(radial,u.xyz)+s*dot(radial,v));
  normal=transpose(mat3(u_curveView))*radial;
  stretch=max(ratio,a.w)/max(.3,abs(dot(radial,ray)));
}`:""}
vec4 tileRow(int i) { return texelFetch(u_curveTiles,ivec2(i & 511,i >> 9),0); }
float decode(vec3 rgb) { return dot(round(rgb*255.0),vec3(1,256,65536)); }
vec4 encode(float v) { return vec4(mod(v,256.0),mod(floor(v/256.0),256.0),floor(v/65536.0),255.0)/255.0; }
float projectedDepth(float axial) {
  vec4 p = u_curveProjection*vec4(0,0,-axial,1);
  return p.z/p.w*.5+.5;
}
void main() {
  ivec2 pixel = ivec2(gl_FragCoord.xy);
  vec4 base = texelFetch(u_curveSolid,pixel,0);
  vec2 tile = tileRow((pixel.y/${e})*u_curveTileColumns + pixel.x/${e}).xy;
  ${u?"o_color=texelFetch(u_curveOwner,pixel,0); o_depth=texelFetch(u_curveOwnerMask,pixel,0); o_aux=base;":""}
  ${g?"o_color=texelFetch(u_curveBaseWorld,pixel,0);o_depth=texelFetch(u_curveBaseRest,pixel,0);":""}
  if (tile.y <= 0.0) ${u||g?"return;":"discard;"}
  vec2 film = (gl_FragCoord.xy*2.0/u_curveViewport-1.0)*u_curveInvProjection;
  vec3 origin = u_curveOrtho ? vec3(film,0) : vec3(0);
  vec3 ray = u_curveOrtho ? vec3(0,0,-1) : normalize(vec3(film,-1));
  float opaque = base.a > 0.0 ? mix(u_curveRange.x,u_curveRange.y,decode(base.rgb)/16777215.0) : u_curveFar;
  vec2 interval = vec2(u_curveNear, min(u_curveFar,opaque+1e-4))/(-ray.z);
  if (!clipRay(u_curveEntry,origin,ray,interval) || !clipRay(u_curveCover,origin,ray,interval))
    ${u||g?"return;":"discard;"}
  float proxyDepth = u_curveHasProxy ? texelFetch(u_curveProxy,pixel,0).r : 1.0;
  ${u||m||g?`
  float nearest = opaque+1e-4; int row = -1;
  `:`
  Hit hits[${t}];
  int count = 0;
  ${i?"vec4 glass = texelFetch(u_curveGlass,pixel,0); float pane = decode(glass.rgb)/16777215.0;":""}
  `}
  int start = int(tile.x);
  for (int j=0; j<int(tile.y); j++) {
    int k = start+j;
    int id = int(tileRow(k >> 2)[k & 3]);
    ${o?"if (!spriteGeometry(int(spanRow(id,7).z),gl_FragCoord.xy/u_curveArtScale)) continue;":""}
    ${l?"int strandCode=int(spanRow(id,7).w); if (strandCode!=0 && !strandVisible(strandCode,gl_FragCoord.xy/u_curveArtScale)) continue;":""}
    Hit hit;
    if (!curveHit(id,origin,ray,interval,hit)) continue;
    float projected = projectedDepth(hit.depth);
    if (proxyDepth < 1.0 && projected > proxyDepth+2e-7) continue;
    ${s?`
    vec3 at = origin+ray*(hit.depth/(-ray.z));
    vec3 world = transpose(mat3(u_curveView))*(at-u_curveView[3].xyz);
    if (sectionMargin(world, hit.depth-u_curveSetback) < 0.0) continue;
    `:""}
    ${u||m||g?`
    if (hit.group > 0.0 && hit.alpha >= 1.0 && hit.depth <= nearest) {
      nearest = hit.depth; row = id;
    }`:`
    // Join overlapping hard intervals, but keep distinct crossings of a coiled strand.
    float front = hit.depth, exit = hit.exitDepth;
    if (hit.group > 0.0) {
      for (int i=0; i<count;) {
        Hit previous = hits[i];
        if (previous.group != hit.group || front > previous.exitDepth+1e-6 || previous.depth > exit+1e-6) {
          i++;
          continue;
        }
        if (previous.depth < hit.depth) hit = previous;
        front = min(front,previous.depth);
        exit = max(exit,previous.exitDepth);
        for (int j=i; j<count-1; ++j) hits[j] = hits[j+1];
        count--;
      }
      hit.depth = front; hit.exitDepth = exit;
    }
    // Keep the nearest layers in depth order. Far fragments beyond this budget
    // cannot hide an in-budget crossing.
    int at = count;
    while (at > 0 && hit.depth <= hits[at-1].depth) at--;
    if (at >= ${t}) continue;
    count = min(count+1,${t});
    for (int i=count-1; i>at; --i) hits[i] = hits[i-1];
    hits[at] = hit;
    `}
  }
  ${u?`
  if (row >= 0) {
    o_color = encode(spanRow(row,6).a);
    o_depth = u_historyOwner ? o_color : vec4(0);
    o_aux = encode(round(clamp((nearest-u_curveRange.x)/(u_curveRange.y-u_curveRange.x),0.0,1.0)*16777215.0));
  }`:g?`
  if(row>=0){
    vec3 at=origin+ray*(nearest/(-ray.z)), rest, rn,n;float footprint;
    curveChart(row,at,ray,rest,rn,n,footprint);
    o_color=vec4(transpose(mat3(u_curveView))*(at-u_curveView[3].xyz),curveMark(row,2).w);
    o_depth=vec4(rest,1);
  }`:m?`
  if (row < 0) discard;
  o_color=vec4(1);`:`
  if (count == 0) discard;
  o_color=vec4(0); o_depth=vec4(0);
  ${a?"o_aux=vec4(0);":""}
  ${i?"o_back=vec4(0); o_through=vec4(0);":""}
  for (int i=0; i<count; i++) {
    Hit hit = hits[i];
    vec4 pigment = spanRow(hit.row,6);
    float normalized = clamp((hit.depth-u_curveRange.x)/(u_curveRange.y-u_curveRange.x),0.0,1.0);
    vec3 rgb = pigment.rgb;
    ${d?`
    vec4 controls=spanRow(hit.row,10);
    if(abs(controls.w)>=1.0){
      float travel=hit.depth/(-ray.z);
      mat3 toWorld=transpose(mat3(u_curveView));
      vec3 at=toWorld*(origin+travel*ray-u_curveView[3].xyz);
      vec3 normal=toWorld*curvePbrNormal(hit.row,origin,ray,travel);
      PbrTap taps[4];
      if(pbrSampleSpecular)for(int j=0;j<4;j++){
        taps[j].coverage=0.0;
        vec2 delta=pbrTapOffset(gl_FragCoord.xy,u_curveArtScale,j);
        vec2 tapFilm=film+delta*2.0/u_curveViewport*u_curveInvProjection;
        vec3 tapOrigin=u_curveOrtho?vec3(tapFilm,0):vec3(0);
        vec3 tapRay=u_curveOrtho?vec3(0,0,-1):normalize(vec3(tapFilm,-1));
        vec2 limits=vec2(u_curveNear,min(u_curveFar,opaque+1e-4))/(-tapRay.z);
        Hit tap;
        if(!clipRay(u_curveEntry,tapOrigin,tapRay,limits)||!clipRay(u_curveCover,tapOrigin,tapRay,limits)||
            !curveHit(hit.row,tapOrigin,tapRay,limits,tap))continue;
        if(proxyDepth<1.0&&projectedDepth(tap.depth)>proxyDepth+2e-7)continue;
        float distance=tap.depth/(-tapRay.z);
        vec3 point=toWorld*(tapOrigin+tapRay*distance-u_curveView[3].xyz);
        ${s?"if(sectionMargin(point,tap.depth-u_curveSetback)<0.0)continue;":""}
        vec3 tapNormal=toWorld*curvePbrNormal(hit.row,tapOrigin,tapRay,distance);
        taps[j]=PbrTap(point,tapNormal,tapNormal,-toWorld*tapRay,min(1.0,tap.alpha/max(1e-5,hit.alpha)));
      }
      rgb=pbrShade(int(controls.w),rgb,normal,normal,toWorld*spanRow(hit.row,1).xyz,-toWorld*ray,at,pbrRestPoint(int(spanRow(hit.row,6).w)-1,at),
        fract(abs(controls.w))*2.0,0.0,0.0,pbrLinear(controls.rgb),taps);
    }`:""}
    ${f?`
    int slot=int(curveMark(hit.row,4).w);
    if(slot>0){
      vec3 at=origin+ray*(hit.depth/(-ray.z)),rest,rn,n;float stretch;
      curveChart(hit.row,at,ray,rest,rn,n,stretch);
      float footprint=2.*u_curveInvProjection.y/u_curveViewport.y*(u_curveOrtho?1.:hit.depth)*stretch;
      rgb=surfaceEngraving(slot,rgb,rest,rn,curveMark(hit.row,4).xyz,n,footprint,u_curveArtScale,0.,vec3(0));
    }`:""}
    if (u_curveFogRange.x < 1.0) rgb = mix(rgb,u_curveFog,smoothstep(u_curveFogRange.x,1.0,normalized)*u_curveFogRange.y);
    ${a?"vec3 mark; rgb = waterPaint(rgb,gl_FragCoord.xy,u_curveViewport,hit.depth,mark);":""}
    ${n?.media?"rgb = envMedia(rgb,gl_FragCoord.xy,u_curveViewport,hit.depth);":""}
    if(u_filterMatte)rgb=vec3(spanRow(hit.row,9).w);
    vec4 ink = vec4(rgb*hit.alpha,hit.alpha);
    float left = 1.0-o_color.a;
    o_color += ink*left;
    ${a?"o_aux += vec4(mark*hit.alpha,hit.alpha)*left;":""}
    ${i?`
    if (glass.a > 0.0 && projectedDepth(hit.depth) > pane+1e-7) o_back += ink*(1.0-o_back.a);
    else if (glass.a > 0.0) o_through.a += hit.alpha*(1.0-o_through.a);
    `:""}
    if (hit.alpha >= 1.0) {
      if (hit.group > 0.0) o_depth=vec4(normalized,0,0,1);
      break;
    }
  }
  `}
}
`}var Yn=8,lx=64,Su=512,T0=44,ux=1024,fx=4e6,jr={spans:1,tiles:2,solid:5,proxy:6,owner:7,mask:8,glass:13},Wo=[0,0,0,0],E0=(e,t)=>e[0]*t[0]+e[1]*t[1]+e[2]*t[2],Fu=[0,0,0];function Jn(e,t){return[0,1,2].map(r=>e[r]*t[0]+e[r+4]*t[1]+e[r+8]*t[2])}function zu(e,t){return Jn(e,t).map((r,a)=>r+e[a+12])}function A0(e,t){let r=t.curveMode;if(r!==void 0&&r!=="curves"&&r!=="splats")throw new RangeError("curveMode expects splats or curves");return!!(e.curveSplats&&(r===void 0?t.curveSplats??e.look?.curveSplats??!0:r==="curves"))}function Mu(e,t,r,a,i,n,s){let o=e.curveSplats.renderKernel,{view:l,clipNear:f,ortho:c}=a,d={view:l,near:f,focal:a.projection[5]*n*.5,width:i,height:n,ortho:c},u=s.artScale??1,m=u===1?d:{...d,width:i/u,height:n/u,focal:d.focal/u},g=Math.ceil(i/Yn),p=Math.ceil(n/Yn),v=Array.from({length:g*p},()=>[]),x=new Uint8Array(t.count),b=[],y=[],_=s.restMarks||s.engraving,{materials:A,materialIds:w}=t.renderMetadata??{},T=(t.anim?.rig||t.anim?.bones||t.reconstructionPose)&&e.splatFrames.create(t,s.time,e.M),R=s.drawOrder&&new Set(s.drawOrder),h=W=>(!s.keep||s.keep(W))&&(!R||R.has(W))&&(!s.visible||s.visible(r[W*16+11])),E=e.curveSplats.subdivision,F=e.curveSplats.strandLod,B=W=>s.engraving?.curve(W)||s.restMarks&&t.curveRest?.[W*16+3],z=s.strandLod&&F.coverageFrame(t,m,{data:r,keep:h,partitionAt:s.geometryCode,protectedLOD:s.protectedLOD,report:s.strandLODFrame,forbidden:W=>B(W)||s.strandForbidden?.(W)}),M=E.prepare(s.curveSubdivision),S=E.frame(t,m,M,{data:r,planes:s.planes,partitionAt:s.geometryCode,keep:W=>h(W)&&!z?.hidden?.has(W)&&!z?.codes?.has(W)&&!z?.opacity?.has(W)&&!B(W)}),I=new Map,D=0,L=0,P=!1,j=!1;for(let W=0;W<t.count;W++){let Y=W*16;if(!o.isRow(r,Y)||(x[W]=1,!h(W)||S?.hidden.has(W)||z?.hidden?.has(W)))continue;let K=S?.geometry.get(W),ae=K?.center??Array.from(r.subarray(Y,Y+3)),te=Math.min(1,z?.opacity?.get(W)??r[Y+3]);if(!(te>0))continue;let pe=r[Y+15],oe=W*o.timingStride,$=t.curveTiming,ne=$?.[oe]&&t.curveTimePrograms?.[$[oe]-1],G,J=T&&T(W);if(ne){if(I.has(ne)||I.set(ne,ne.sample(s.time)),G=o.timeWindow($,oe,I.get(ne),ne.trail,s.time),!G)continue;te=o.timedOpacity(te,G.fade,pe),J&&(G={...G,direction:e.M.app(J.basis().anchor,G.direction)})}let X=o.clipPlanes(t.curveClips,W,ae,1,J),re=o.prepare(K?.data??r,K?0:Y,ae,1,te,d,X,G);if(!re)continue;let[V,Z,H,Q]=re.bounds;if(V>=i||H<0||Z>=n||Q<0)continue;let Se=Math.max(0,Math.floor(V/Yn)),ge=Math.min(g-1,Math.floor(H/Yn)),xe=Math.max(0,Math.floor(Z/Yn)),ye=Math.min(p-1,Math.floor(Q/Yn)),Te=b.length/T0;for(let Ve=xe;Ve<=ye;Ve++)for(let Ke=Se;Ke<=ge;Ke++){let Xe=v[Ve*g+Ke];if(Xe.push(Te),L=Math.max(L,Xe.length),++D>fx||L>ux)throw new RangeError("Interactive finite curves exceeded the tile budget. Reduce curve density or use curveMode: splats.")}let Fe=(re.clips??[]).map(({point:Ve,normal:Ke})=>{let Xe=Jn(l,Ke),ut=zu(l,Ve);return{plane:[...Xe,-E0(Xe,ut)],at:[...ut,0]}}),Re=Number(re.beta)+2*+!!re.group+4*+!!re.major+8*Number(re.flattened),Oe=r[Y+7],je=!t.renderMetadata?.muteEmission?.[W]&&o.emissionAt(t.curveMaterials,W),de=s.pbrTargets&&s.pbrTargets(W),Ue=t.curveMaterials?.[W*o.materialStride],Ce=de&&s.pbrUseAlbedo&&t.materialAlbedo?.[W],_e=(Ce?[Ce-1>>16,Ce-1>>8&255,Ce-1&255]:[Oe&255,Oe>>8&255,Oe>>16&255]).map((Ve,Ke)=>Math.min(1,Ve/255+(de?0:je?.[Ke]??0))),me=s.geometryCode?.(W)??0,Ne=z?.codes?.get(W)??0;P||(P=me!==0),j||(j=Ne!==0);let st=Fe[1]?.at??Wo,tt=s.filter?.at(A?.[w?.[W]])??1;if(b.push(...zu(l,re.from),re.radius,...Jn(l,re.axis),re.length,...re.major?Jn(l,re.major):Fu,Re,...re.minor?Jn(l,re.minor):Fu,re.opacity,...Fe[0]?.plane??Wo,...Fe[1]?.plane??Wo,..._e,W+1,re.group,re.tau,me,Ne,...Fe[0]?.at??Wo,st[0],st[1],st[2],tt,...je||Fu,de?(de+.5*(Ue?Ue-1:t.splatRoughness?.[W]??.45))*(s.pbrReceives?.(W)===!1?-1:1):0),_){let{V:Ve}=e,Ke=!K&&t.curveRest?.[Y+3]?t.curveRest.subarray(Y,Y+16):void 0,Xe=o.spanShape(K?.data??r,K?0:Y,1),ut=t.curveStations?.subarray(W*o.stationStride+4,W*o.stationStride+7),ie=!K&&ut?.some(Boolean)&&E0(ut,Xe.axis)<0?Ve.mul(Xe.axis,-1):Xe.axis,Pe=Ke?Array.from(Ke.subarray(4,7)):ie,ue=Ke?Array.from(Ke.subarray(12,15)):re.major??Ve.perp(ie),ee=Ke?Array.from(Ke.subarray(8,11)):ue;y.push(...zu(l,ae),Xe.half,...Jn(l,ie),(Ke?.[7]??Xe.radius)/Xe.radius,...Jn(l,ue),s.restMarks?.slot(W)??0,...Ke?.subarray(0,3)??ae,Ke?.[3]??Xe.half,...Pe,s.engraving?.curve(W)??0,...ee,0)}}let U=v.length*4,O=new Float32Array(U+D),q=U;for(let[W,Y]of v.entries())O[W*4]=q,O[W*4+1]=Y.length,O.set(Y,q),q+=Y.length;return{spans:Float32Array.from(b),tiles:O,columns:g,rows:x,count:b.length/T0,references:D,peakTile:L,masked:P,strandMasked:j,..._&&{marks:Float32Array.from(y)},...S&&{subdivision:S.stats},...z&&{strandLod:z.stats}}}function R0(e,{target:t,table:r,program:a,maxSize:i,textureUnit:n,fullscreen:s,cutaway:o,spriteLOD:l,strandLOD:f,print:c,pbrGLSL:d}){let u=r(Su,jr.spans,i),m=r(Su,jr.tiles,i),g=new Map,p=t(3),v,x;function b(y,_,A,w,k){let{mode:T="color",wet:R,water:h,env:E,layeredGlass:F,glass:B,fog:z,section:M,clip:S,cover:I,proxy:D,engraving:L,anchors:P,filterMatte:j,historyOwner:U,artScale:O=1,pbrUniforms:q,bindPbr:W}=k,Y=T==="owner",K=T==="color"&&!!L&&!j,ae=T==="color"&&!j&&!!q,te=ae&&!!k.pbrSpecularSampling,pe=ae&&!!k.pbrBands,oe=[T,!!R,R?.airPockets,R?.layered,R?.atlas,!!E?.media,!!E?.lit,!!M,!!F,y.masked,y.strandMasked,K,ae,te,pe].join("/");g.has(oe)||g.set(oe,a(k0({mode:T,tileSize:Yn,layers:lx,wet:R,layeredGlass:F,environment:E,section:M?o:void 0,spriteLOD:y.masked?l:void 0,strandLOD:y.strandMasked?f:void 0,engraving:K,print:c,pbr:ae?(te?`#define INK_PBR_FOOTPRINT
`:"")+(pe?`#define INK_PBR_BANDS
`:"")+d:void 0})));let $=g.get(oe),{width:ne,height:G}=A;u.bind(),m.bind(),n(jr.solid,A.textures[2]),n(jr.proxy,D??A.textures[2]),Y&&(n(jr.owner,A.textures[0]),n(jr.mask,A.textures[1])),B&&n(jr.glass,B),K&&L.bind(),P&&(n(10,P.textures[0]),n(11,P.textures[1])),(K||P)&&x.bind(),ae&&W(),e.disable(e.DEPTH_TEST),T==="color"?(e.enable(e.BLEND),e.blendFunc(e.ONE,e.ONE_MINUS_SRC_ALPHA)):e.disable(e.BLEND),s($,_.framebuffer,ne,G,{u_curveSpans:jr.spans,u_curveTiles:jr.tiles,u_curveSolid:jr.solid,u_curveProxy:jr.proxy,u_curveOwner:jr.owner,u_curveOwnerMask:jr.mask,u_curveGlass:jr.glass,u_curveViewport:[ne,G],u_curveRange:w.depthRange,u_curveInvProjection:[1/w.projection[0],1/w.projection[5]],u_curveTileColumns:y.columns,u_curveEntry:S,u_curveCover:I??Wo,u_curveView:w.view,u_curveProjection:w.projection,u_curveNear:w.clipNear,u_curveFar:w.clipFar,u_curveSetback:w.setback,u_curveOrtho:w.ortho,u_curveHasProxy:!!D,u_curveArtScale:O,u_filterMatte:!!j,u_historyOwner:!!U,u_curveFog:z.color,u_curveFogRange:z.range,u_curveMarks:12,u_curveBaseWorld:10,u_curveBaseRest:11,...h,...E?.uniforms,...M,...K&&L.uniforms,...ae&&q}),e.disable(e.BLEND)}return{prepare(y){y.marks&&(x??(x=r(Su,12,i)),x.upload(y.marks)),u.upload(y.spans),m.upload(y.tiles)},draw:b,anchors(y,_,A,w,k){return v??(v=t(2,{floating:!0})),v.resize(_.width,_.height),b(y,v,_,A,{...w,mode:"anchors",anchors:k}),v},owner(y,_,A,w){return p.resize(_.width,_.height),b(y,p,_,A,{...w,mode:"owner"}),p}}}var vc=`
int addressAxis(int n, int size, int edge) {
  if (edge == 0) return clamp(n, 0, size - 1);
  if (edge == 1) return n >= 0 && n < size ? n : -1;
  int span = edge == 3 ? size * 2 : size;
  int at = n - (n / span) * span;
  if (at < 0) at += span;
  return at < size ? at : span - 1 - at;
}
`;var bc=Symbol("rendered camera");function gc(e,t){return{[bc](r){t(r),e[bc]?.(r)}}}var Ui=`
vec4 layerTexel(sampler2D image, ivec2 pos, ivec2 size, bool topDown) {
  if (!topDown) pos.y = size.y - 1 - pos.y;
  return texelFetch(image, pos, 0);
}

vec4 layerRegionAt(sampler2D image, vec2 pixel, vec2 outputSize, ivec4 region, bool topDown, bool linear) {
  ivec2 size = region.zw, origin = region.xy, full = textureSize(image, 0);
  vec2 uv = pixel * vec2(size) / outputSize;
  if (!linear) return layerTexel(image, origin + clamp(ivec2(uv), ivec2(0), size - 1), full, topDown);
  vec2 pos = clamp(uv - 0.5, vec2(0.0), vec2(size) - 1.0);
  ivec2 p = ivec2(pos), q = min(p + 1, size - 1);
  vec2 f = fract(pos);
  return mix(mix(layerTexel(image, origin + p, full, topDown), layerTexel(image, origin + ivec2(q.x, p.y), full, topDown), f.x),
    mix(layerTexel(image, origin + ivec2(p.x, q.y), full, topDown), layerTexel(image, origin + q, full, topDown), f.x), f.y);
}

vec4 layerAt(sampler2D image, vec2 pixel, vec2 outputSize, bool topDown, bool linear) {
  return layerRegionAt(image, pixel, outputSize, ivec4(ivec2(0), textureSize(image, 0)), topDown, linear);
}

vec4 placedLayerAt(sampler2D image, vec2 pixel, vec4 dest, ivec4 region, bool topDown, bool linear) {
  vec2 position = pixel - dest.xy;
  if (any(lessThan(position, vec2(0.0))) || any(greaterThanEqual(position, dest.zw))) return vec4(0.0);
  return layerRegionAt(image, position, dest.zw, region, topDown, linear);
}
`,Pu=`
uniform highp sampler2D u_layerDepth, u_sceneDepth;
uniform vec2 u_sceneDepthRange;
uniform float u_layerDepthBias, u_fixedLayerDepth;
uniform bool u_depthLayer, u_layerDepthMatch, u_hasLayerDepth;

vec4 depthLayerTap(sampler2D image, ivec2 pos, ivec4 region, bool topDown, float receiver, bool sky) {
  float depth = u_hasLayerDepth ? texelFetch(u_layerDepth, pos, 0).r : u_fixedLayerDepth;
  bool visible = u_layerDepthMatch ? (sky ? isinf(depth) : abs(depth - receiver) <= u_layerDepthBias) :
    (sky || depth <= receiver + u_layerDepthBias);
  return visible ? layerTexel(image, region.xy + pos, textureSize(image, 0), topDown) : vec4(0.0);
}

vec4 guidedLayerAt(sampler2D image, vec2 pixel, vec2 outputSize, vec4 dest, ivec4 region, bool topDown, bool linear) {
  if (!u_depthLayer) return placedLayerAt(image, pixel, dest, region, topDown, linear);
  vec2 local = pixel - dest.xy;
  if (any(lessThan(local, vec2(0.0))) || any(greaterThanEqual(local, dest.zw))) return vec4(0.0);
  vec4 guide = layerAt(u_sceneDepth, pixel, outputSize, false, false);
  vec3 bytes = floor(guide.rgb * 255.0 + 0.5);
  float receiver = mix(u_sceneDepthRange.x, u_sceneDepthRange.y,
    dot(bytes, vec3(1.0, 256.0, 65536.0)) / 16777215.0);
  bool sky = guide.a < 0.5;
  ivec2 size = region.zw;
  vec2 uv = local * vec2(size) / dest.zw;
  if (!linear) return depthLayerTap(image, clamp(ivec2(uv), ivec2(0), size - 1), region, topDown, receiver, sky);
  vec2 at = clamp(uv - 0.5, vec2(0.0), vec2(size - 1));
  ivec2 a = ivec2(at), b = min(a + 1, size - 1);
  vec2 f = fract(at);
  return mix(mix(depthLayerTap(image, a, region, topDown, receiver, sky),
                 depthLayerTap(image, ivec2(b.x, a.y), region, topDown, receiver, sky), f.x),
             mix(depthLayerTap(image, ivec2(a.x, b.y), region, topDown, receiver, sky),
                 depthLayerTap(image, b, region, topDown, receiver, sky), f.x), f.y);
}
`;function Cu(e,t,r,a,i){let n,s,o;return(l,f,c)=>{let d=l?.depthTest,u=l?.depths;if(d&&!f)throw new Error("Depth-tested compositing needs the scene depth attachment");return u?(e.activeTexture(e.TEXTURE0+i),n??(n=t.texture()),r(i,n),s!==l.w||o!==l.h?(s=l.w,o=l.h,e.texImage2D(e.TEXTURE_2D,0,e.R32F,s,o,0,e.RED,e.FLOAT,u)):e.texSubImage2D(e.TEXTURE_2D,0,0,0,s,o,e.RED,e.FLOAT,u)):r(i,c),r(a,f?.texture??c),{u_depthLayer:!!d,u_layerDepthMatch:d?.mode==="match",u_hasLayerDepth:!!u,u_sceneDepth:a,u_layerDepth:i,u_sceneDepthRange:f?.range??[0,1],u_layerDepthBias:d?.bias??0,u_fixedLayerDepth:d?.depth??0}}}var dx=`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_layer;
uniform vec2 u_outputSize;
uniform vec4 u_dest;
uniform ivec4 u_region;
uniform bool u_topDown, u_linear, u_opaque;
uniform float u_opacity;
out vec4 color;

${Ui}
${Pu}

void main() {
  vec2 pixel = vec2(gl_FragCoord.x, u_outputSize.y - gl_FragCoord.y);
  color = guidedLayerAt(u_layer, pixel, u_outputSize, u_dest, u_region, u_topDown, u_linear);
  if (u_opaque) color.a = 1.0;
  color *= u_opacity;
}`;function S0(e,{program:t,resources:r,target:a,textureUnit:i,fullscreen:n}){let s=t(dx),o=a(),l=r.texture(),f=Cu(e,r,i,1,2),c=0,d=0;return function(m,g,p,v,x,b,y){let{w:_,h:A}=p;o.resize(p.world.w,p.world.h),b(m,g,p.world.w,p.world.h,o.framebuffer);let w=typeof v=="function"?v():v;if(x||(e.canvas.width!==_&&(e.canvas.width=_),e.canvas.height!==A&&(e.canvas.height=A)),e.disable(e.DEPTH_TEST),e.disable(e.CULL_FACE),e.disable(e.STENCIL_TEST),e.disable(e.SCISSOR_TEST),e.disable(e.BLEND),e.colorMask(!0,!0,!0,!0),i(0,o.textures[0]),n(s,x,_,A,{u_layer:0,u_outputSize:[_,A],u_topDown:!1,u_opaque:!0,u_dest:[0,0,_,A],u_region:[0,0,o.width,o.height],u_linear:p.world.filter==="linear",u_opacity:1,...f(null,null,o.textures[0])}),w.length){e.enable(e.BLEND),e.blendEquation(e.FUNC_ADD);for(let k of w)k.gpu?i(0,k.gpu.texture):(i(0,l),c!==k.w||d!==k.h?(e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,k.w,k.h,0,e.RGBA,e.UNSIGNED_BYTE,k.data),c=k.w,d=k.h):e.texSubImage2D(e.TEXTURE_2D,0,0,0,k.w,k.h,e.RGBA,e.UNSIGNED_BYTE,k.data)),e.blendFuncSeparate(e.ONE,k.blend==="add"?e.ONE:e.ONE_MINUS_SRC_ALPHA,e.ONE,e.ONE_MINUS_SRC_ALPHA),n(s,x,_,A,{...f(k,y?.(),o.textures[0]),u_topDown:!k.gpu,u_opaque:!1,u_dest:k.dest,u_region:k.gpu?.region??[0,0,k.w,k.h],u_linear:k.filter==="linear",u_opacity:k.opacity});e.disable(e.BLEND)}e.activeTexture(e.TEXTURE0)}}var F0=`
precision highp float;
precision highp int;
uniform sampler2D u_input, u_mask, u_owner, u_selected, u_depth, u_groups, u_work;
uniform vec2 u_size, u_workSize, u_depthRange;
uniform bool u_packedDepth, u_hasMask, u_hasSelect, u_hasDepth, u_hasGroups, u_depthMask, u_depthInvert, u_background, u_protect, u_sourceMask, u_outputMask, u_linear;
uniform vec3 u_depthWindow, u_tint;
uniform int u_kind, u_samples, u_side, u_span;
uniform float u_depthThreshold, u_opacity, u_radius, u_threshold, u_intensity, u_inner, u_width, u_relativeDepth;
uniform vec2 u_offset, u_center, u_blockSize, u_sortThreshold;
uniform float u_radial, u_probability;
uniform uint u_seed, u_tick;
uniform bool u_horizontal, u_descending;
${Ui}
vec4 readAt(vec2 p){return layerAt(u_input,p,u_size,false,false);}
bool inside(vec2 p){return all(greaterThanEqual(p,vec2(0.0)))&&all(lessThan(p,u_size));}
float zAt(vec2 p){
  if(!u_hasDepth)return 1e20;
  vec4 value=layerAt(u_depth,p,u_size,false,false);
  float n=u_packedDepth?(value.a<.5?1.0:dot(round(value.rgb*255.0),vec3(1.0,256.0,65536.0))/16777215.0):value.r;
  return n>=1.0?1e20:mix(u_depthRange.x,u_depthRange.y,n);
}
int ownerAt(vec2 p){
  ivec3 bytes=ivec3(floor(layerAt(u_owner,p,u_size,false,false).rgb*255.0+.5));
  return bytes.r+bytes.g*256+bytes.b*65536;
}
vec4 groupAt(vec2 p){
  if(!u_hasGroups)return vec4(0.0);
  int id=ownerAt(p),width=textureSize(u_groups,0).x;
  return texelFetch(u_groups,ivec2(id%width,id/width),0);
}
float weightAt(vec2 p){
  float weight=u_hasMask?layerAt(u_mask,p,u_size,false,false).r:1.0;
  if(u_hasSelect){int id=ownerAt(p),width=textureSize(u_selected,0).x;weight*=texelFetch(u_selected,ivec2(id%width,id/width),0).r;}
  if(u_depthMask){
    float z=zAt(p),edge=min(z-u_depthWindow.x,u_depthWindow.y-z);
    float a=u_depthWindow.z>0.0?clamp(edge/u_depthWindow.z,0.0,1.0):step(0.0,edge);
    weight*=z>1e19?(u_background?1.0:0.0):(u_depthInvert?1.0-a:a);
  }
  return weight;
}
bool compatible(vec2 p,vec2 q,bool emission){
  if(!inside(q))return false;
  float a=zAt(p),b=zAt(q);bool skyA=a>1e19,skyB=b>1e19;
  if(emission)return skyA||(!skyB&&b<=a+u_depthThreshold);
  return skyA==skyB&&(skyA||abs(a-b)<=u_depthThreshold)&&(!u_protect||groupAt(p)==groupAt(q));
}
float luminance(vec4 c){return dot(c.rgb,vec3(.2126,.7152,.0722))/max(1e-9,c.a);}
vec3 linearRGB(vec3 c){return mix(pow((c+.055)/1.055,vec3(2.4)),c/12.92,lessThanEqual(c,vec3(.04045)));}
vec3 displayRGB(vec3 c){return mix(1.055*pow(max(c,vec3(0.0)),vec3(1.0/2.4))-.055,c*12.92,lessThanEqual(c,vec3(.0031308)));}
uint hash(uint x){x=(x^(x>>16))*0x7feb352du;x=(x^(x>>15))*0x846ca68bu;return x^(x>>16);}
vec2 sortAt(int n,vec2 p){return u_horizontal?vec2((float(n)+.5)*u_size.x/u_workSize.x,p.y):vec2(p.x,(float(n)+.5)*u_size.y/u_workSize.y);}
bool eligible(vec2 p,vec2 q){
  if(!compatible(q,p,false)||(u_sourceMask&&weightAt(p)<=0.0))return false;
  vec4 c=readAt(p);float l=luminance(c);
  return c.a>0.0&&l>=u_sortThreshold.x&&l<=u_sortThreshold.y;
}
`,px=`#version 300 es
${F0}
out vec4 color;
void main(){
  vec2 site=vec2(gl_FragCoord.x,u_workSize.y-gl_FragCoord.y),p=site*u_size/u_workSize;
  vec4 base=readAt(p),result=base;
  if(u_kind==8||u_kind==9){
    vec3 sum=vec3(0.0);
    for(int k=0;k<64;k++){
      if(k>=u_samples)break;
      float t=(float(k)+.5)/float(u_samples),r=u_radius*sqrt(u_kind==9?u_inner*u_inner+t*(1.0-u_inner*u_inner):t),a=float(k)*2.39996323;
      vec2 q=p+r*vec2(cos(a),sin(a));
      if(!compatible(p,q,true))continue;
      vec4 c=readAt(q);float bright=max(c.r,max(c.g,c.b))/max(c.a,1e-9);
      float amount=clamp((bright-u_threshold)/(1.0-u_threshold),0.0,1.0)*(u_sourceMask?weightAt(q):1.0)*(u_kind==8?exp(-2.0*t):1.0);
      sum+=linearRGB(c.rgb/max(c.a,1e-9))*c.a*amount*u_tint/float(u_samples);
    }
    color=vec4(sum*u_intensity*(u_kind==8?2.35:1.0),1.0);return;
  }
  if(u_kind==10){
    float z=zAt(p),coverage=0.0;vec4 g=groupAt(p);
    for(int k=0;k<8;k++){
      if(k>=u_samples)break;float a=float(k)*6.28318530718/float(u_samples);vec2 q=p+u_width*vec2(cos(a),sin(a));if(!inside(q))continue;
      float nz=zAt(q);vec4 ng=groupAt(q);bool near=z<nz,far=nz<z,sky=z>1e19,nsky=nz>1e19;
      bool boundary=sky!=nsky||!sky&&!nsky&&abs(z-nz)>max(u_depthThreshold,min(z,nz)*u_relativeDepth)||u_protect&&g!=ng;
      if(!boundary)continue;
      if(u_side!=1&&!sky&&(near||g!=ng&&!far))coverage=max(coverage,u_sourceMask?weightAt(p):1.0);
      if(u_side!=0&&!nsky&&(far||g!=ng&&!near))coverage=max(coverage,u_sourceMask?weightAt(q):1.0);
    }
    color=vec4(u_tint,coverage);return;
  }
  if(u_kind==11){
    vec2 offset=u_offset+(p/u_size-u_center)*u_radial;
    if(compatible(p,p+offset,false)&&(!u_sourceMask||weightAt(p+offset)>0.0))result.r=readAt(p+offset).r;
    if(compatible(p,p-offset,false)&&(!u_sourceMask||weightAt(p-offset)>0.0))result.b=readAt(p-offset).b;
  }else if(u_kind==12){
    uvec2 block=uvec2(floor(p/u_blockSize));
    uint key=hash(block.x*73856093u^block.y*19349663u^u_tick*83492791u^u_seed);
    if(float(key>>8u)/16777216.0<u_probability){
      vec2 q=p+u_offset*((key&1u)==1u?1.0:-1.0);
      if(compatible(p,q,false)&&(!u_sourceMask||weightAt(q)>0.0))result=readAt(q);
    }
  }else if(u_kind==13){
    int center=int(u_horizontal?site.x:site.y),extent=int(u_horizontal?u_workSize.x:u_workSize.y),start=center/u_span*u_span;
    if(eligible(p,p)){
      int left=center,right=center;
      for(int k=0;k<32;k++){if(left<=start||!eligible(sortAt(left-1,p),sortAt(left,p)))break;left--;}
      for(int k=0;k<32;k++){if(right+1>=min(start+u_span,extent)||!eligible(sortAt(right+1,p),sortAt(right,p)))break;right++;}
      // Bounded insertion sort. Each bucket is <=32 working cells; the resource
      // plan charges its quadratic comparison cost as well as source samples.
      vec4 values[32];int count=right-left+1;
      for(int k=0;k<32;k++){
        if(k>=count)break;
        vec4 value=readAt(sortAt(left+k,p));int dest=k;
        for(int j=0;j<32;j++){
          if(dest<=0)break;
          float d=(luminance(values[dest-1])-luminance(value))*(u_descending?-1.0:1.0);
          if(d<=0.0)break;values[dest]=values[dest-1];dest--;
        }
        values[dest]=value;
      }
      result=values[center-left];
    }
  }
  float gate=u_sourceMask?weightAt(p):1.0;
  color=vec4((vec3(128.0)+(result.rgb-base.rgb)*gate*127.0)/255.0,1.0);
}`,hx=`#version 300 es
${F0}
out vec4 color;
void main(){
  vec2 p=vec2(gl_FragCoord.x,u_size.y-gl_FragCoord.y);vec4 base=readAt(p);color=base;
  float amount=u_opacity*(u_outputMask?weightAt(p):1.0);if(amount<=0.0)return;
  vec2 uv=p*u_workSize/u_size-.5,origin=floor(uv),fraction=fract(uv);
  vec4 sum=vec4(0.0);float norm=0.0;bool glow=u_kind==8||u_kind==9;
  for(int k=0;k<4;k++){
    if(!u_linear&&k>0)break;
    vec2 index=clamp(u_linear?origin+vec2(k%2,k/2):floor(uv+.5),vec2(0.0),u_workSize-1.0);
    vec2 q=(index+.5)*u_size/u_workSize;
    if(!compatible(p,q,glow||u_kind==10&&u_side!=0))continue;
    float a=u_linear?(k%2==1?fraction.x:1.0-fraction.x)*(k>=2?fraction.y:1.0-fraction.y):1.0;
    sum+=layerAt(u_work,index+.5,u_workSize,false,false)*a;norm+=a;
  }
  if(norm<=0.0)return;sum/=norm;
  if(glow)color.rgb=displayRGB(linearRGB(base.rgb/max(base.a,1e-9))+sum.rgb*amount)*base.a;
  else if(u_kind==10)color.rgb=mix(base.rgb,sum.rgb*base.a,sum.a*amount);
  else color.rgb=base.rgb+(sum.rgb*255.0-128.0)/127.0*amount;
  color.rgb=clamp(color.rgb,vec3(0.0),vec3(base.a));
}`;function z0(e,{program:t,target:r,textureUnit:a,fullscreen:i}){let n,s,o;return function(f,c,d,u,m,g,p,v){n??(n=t(px)),s??(s=t(hx)),e.activeTexture(e.TEXTURE10),o??(o=r()),o.resize(c.width,c.height),a(0,v),a(10,o.textures[0]);let x={...u,u_work:10,u_groups:9,u_workSize:[c.width,c.height],u_kind:f.operation,u_sourceMask:f.maskMode!=="output",u_outputMask:f.maskMode!=="source",u_protect:f.protectObjects,u_linear:f.budget.filter==="linear",u_samples:c.samples,u_tint:(f.tint??f.color??[255,255,255]).map(b=>b/255),u_radius:f.radius??1,u_threshold:Array.isArray(f.threshold)?0:f.threshold??0,u_intensity:f.intensity??1,u_inner:f.inner??0,u_width:f.width??1,u_relativeDepth:f.relativeDepth??0,u_side:["inner","outer","both"].indexOf(f.side),u_offset:f.offset??[0,0],u_center:f.center??[.5,.5],u_radial:f.radial??0,u_blockSize:f.blockSize??[1,1],u_probability:f.probability??0,u_seed:f.seed??1,u_tick:Math.floor(p*(f.rate??0))>>>0,u_span:Math.min(f.span??2,c.samples),u_sortThreshold:Array.isArray(f.threshold)?f.threshold:[0,1],u_horizontal:f.axis!=="y",u_descending:f.descending??!1};i(n,o.framebuffer,c.width,c.height,x),i(s,d.framebuffer,m,g,x)}}var Du=Symbol("render graph raster capture"),Ta=Symbol("render graph owner capture"),Iu=Symbol("render graph effect pixel"),P0=`
bool tileDue(vec2 pixel, ivec3 tiles, ivec4 cycle) {
  if (cycle.w <= 0) return false;
  ivec2 tile = ivec2(pixel) / tiles.xy;
  int index = tile.y * tiles.z + tile.x, period = cycle.x;
  int offset = ((index % period) * cycle.y) % period;
  return (cycle.z + period - offset) % period < cycle.w;
}
`;function M0(e,t){return e?{cycle:[e.every,e.step,(e.head-e.phase+e.every)%e.every,e.span],tiles:[...e.size,Math.ceil(t/e.size[0])]}:{cycle:[1,0,0,0],tiles:[1,1,1]}}var mx=`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_input, u_mask, u_owner, u_selected, u_depth, u_history, u_auxMask;
uniform highp sampler2D u_source;
uniform highp sampler2D u_rows, u_schedulePalette;
uniform bool u_scheduleIndexed, u_addressLinear;
uniform ivec2 u_addressEdges;
uniform vec4 u_windowCrop, u_windowDest, u_windowLine, u_windowInk;
uniform float u_windowBorder, u_windowLeader;
uniform bool u_windowLinear, u_windowHasSourceMask;
uniform highp sampler3D u_cube;
uniform vec2 u_size, u_passSize, u_offset, u_amplitude;
uniform bool u_packedDepth, u_depthMask, u_depthInvert, u_background, u_displayMask, u_budgetLinear;
uniform vec3 u_depthWindow;
uniform int u_operation;
uniform int u_effectProbe;
uniform vec2 u_effectPoint;
uniform bool u_hasMask, u_hasSelect, u_hasRect, u_invert, u_layer, u_linear, u_add, u_enabled;
uniform float u_opacity, u_feather, u_line, u_frequency, u_phase, u_cubeSize;
uniform bool u_reflectX;
uniform vec4 u_rect, u_layerDest;
uniform ivec4 u_layerRegion;
uniform bool u_layerTopDown;
uniform bool u_layerProjected;
uniform vec3 u_chartOrigin, u_chartU, u_chartV, u_chartNormal;
uniform vec4 u_chartBounds;
uniform float u_chartReach;
uniform vec3 u_volumeAt, u_extent, u_eye;
uniform vec2 u_depthRange, u_projectionScale;
uniform mat4 u_view;
uniform bool u_volume, u_ortho, u_captureHistory, u_hasHistory, u_hold, u_hasAuxMask, u_hasFlow;
uniform float u_volumeFeather, u_decay;
uniform vec2 u_feedbackPivot, u_feedbackTransform, u_threshold;
uniform float u_blockSize, u_gain;
uniform bool u_feedbackLinear, u_hasThreshold;
uniform bool u_scanlines, u_rejectDepth, u_hasDepth, u_isolated, u_over, u_wrap;
uniform bool u_rawMotion, u_motionPerFrame, u_needsRawMotion, u_blockMemory, u_hasBlockHold;
uniform sampler2D u_blockHold;
uniform vec4 u_blockRect;
uniform ivec4 u_blockCycle;
uniform ivec3 u_blockTiles;
uniform float u_depthThreshold;
uniform vec2 u_flowScale, u_flowVelocity, u_flowBlock;
uniform float u_smearElapsed;
out vec4 color;

${Ui}
${Pu}
${P0}

float depthAt(vec2 pixel) {
  ivec2 size = textureSize(u_depth, 0);
  ivec2 site = min(ivec2(pixel / u_size * vec2(size)), size - 1);
  vec4 value=texelFetch(u_depth, ivec2(site.x, size.y - 1 - site.y), 0);
  return u_packedDepth ? (value.a<.5 ? 1.0 : dot(round(value.rgb*255.0),vec3(1.0,256.0,65536.0))/16777215.0) : value.r;
}

vec3 worldAt(vec2 pixel, float depth) {
  ivec2 size = textureSize(u_depth, 0);
  ivec2 site = min(ivec2(pixel / u_size * vec2(size)), size - 1);
  vec2 uv = (vec2(site) + .5) / vec2(size);
  vec2 plane = (uv * vec2(2.0, -2.0) + vec2(-1.0, 1.0)) * u_projectionScale;
  vec3 local = vec3(plane * (u_ortho ? 1.0 : depth), -depth);
  return u_eye + vec3(dot(u_view[0].xyz, local), dot(u_view[1].xyz, local), dot(u_view[2].xyz, local));
}

int projectedCellAt(vec2 pixel, out ivec2 cell) {
  if (!u_hasDepth) return 0;
  float normalized = depthAt(pixel);
  if (normalized >= 1.0) return 0;
  vec3 offset = worldAt(pixel, mix(u_depthRange.x, u_depthRange.y, normalized)) - u_chartOrigin;
  if (abs(dot(offset, u_chartNormal)) > u_chartReach) return 1;
  vec2 uv = (vec2(dot(offset, u_chartU), dot(offset, u_chartV)) - u_chartBounds.xy) /
    (u_chartBounds.zw - u_chartBounds.xy);
  if (any(lessThan(uv, vec2(0.0))) || any(greaterThanEqual(uv, vec2(1.0)))) return 2;
  cell = min(ivec2(uv * vec2(u_layerRegion.zw)), u_layerRegion.zw - 1);
  return 3;
}

vec4 projectedTexel(ivec2 cell) {
  return layerTexel(u_source, u_layerRegion.xy + cell,
    textureSize(u_source, 0), u_layerTopDown);
}

vec4 projectedLayerAt(vec2 pixel) {
  ivec2 cell;
  return projectedCellAt(pixel, cell) == 3 ? projectedTexel(cell) : vec4(0.0);
}

${vc}

vec4 addressedColor(ivec2 site, ivec2 size) {
  int x = addressAxis(site.x, size.x, u_addressEdges.x);
  int y = addressAxis(site.y, size.y, u_addressEdges.y);
  return x < 0 || y < 0 ? vec4(0.0) : texelFetch(u_source, ivec2(x, size.y - 1 - y), 0);
}

vec4 textureAddress(vec2 uv) {
  ivec2 size = textureSize(u_source, 0);
  vec2 at = uv * vec2(size);
  if (!u_addressLinear) return addressedColor(ivec2(floor(at)), size);
  at -= .5;
  ivec2 p = ivec2(floor(at));
  vec2 f = fract(at);
  return mix(mix(addressedColor(p, size), addressedColor(p + ivec2(1, 0), size), f.x),
    mix(addressedColor(p + ivec2(0, 1), size), addressedColor(p + ivec2(1), size), f.x), f.y);
}

vec4 windowTap(ivec2 site, ivec2 size) {
  site = clamp(site, ivec2(0), size - 1);
  site.y = size.y - 1 - site.y;
  vec4 sampleColor = texelFetch(u_source, site, 0);
  return u_windowHasSourceMask ? sampleColor * texelFetch(u_auxMask, site, 0).r : sampleColor;
}

vec4 windowPixel(vec2 pixel) {
  vec2 local = pixel - u_windowDest.xy;
  if (all(greaterThanEqual(local, vec2(0.0))) && all(lessThan(local, u_windowDest.zw))) {
    vec2 edges = min(local, u_windowDest.zw - local);
    if (min(edges.x, edges.y) < u_windowBorder) return u_windowInk;
    ivec2 size = textureSize(u_source, 0);
    if (!u_windowLinear) {
      if (any(lessThanEqual(u_windowCrop.xy + u_windowCrop.zw, vec2(0.0))) ||
          any(greaterThanEqual(u_windowCrop.xy, vec2(size)))) return vec4(0.0);
      ivec2 donor = ivec2(u_windowCrop.xy) + (2 * ivec2(local) + 1) * ivec2(u_windowCrop.zw) / (2 * ivec2(u_windowDest.zw));
      return any(lessThan(donor, ivec2(0))) || any(greaterThanEqual(donor, size)) ? vec4(0.0) : windowTap(donor, size);
    }
    vec2 at = u_windowCrop.xy + local * u_windowCrop.zw / u_windowDest.zw;
    if (any(lessThan(at, vec2(0.0))) || any(greaterThanEqual(at, vec2(size)))) return vec4(0.0);
    at -= .5;
    ivec2 p = ivec2(floor(at));
    vec2 f = fract(at);
    return mix(mix(windowTap(p, size), windowTap(p + ivec2(1, 0), size), f.x),
      mix(windowTap(p + ivec2(0, 1), size), windowTap(p + ivec2(1), size), f.x), f.y);
  }
  if (u_windowLeader > 0.0) {
    vec2 line = u_windowLine.zw - u_windowLine.xy;
    vec2 from = pixel - u_windowLine.xy;
    vec2 delta = from - line * clamp(dot(from, line) / dot(line, line), 0.0, 1.0);
    if (dot(delta, delta) <= u_windowLeader * u_windowLeader * .25) return u_windowInk;
  }
  return vec4(0.0);
}

void main() {
  ivec2 pos = ivec2(gl_FragCoord.xy);
  vec2 pixel = vec2(gl_FragCoord.x, u_passSize.y - gl_FragCoord.y) * u_size / u_passSize;
  if (u_effectProbe != 0) pixel = u_effectPoint;
  if (u_effectProbe == 1) { color = layerAt(u_owner, pixel, u_size, false, false); return; }
  vec4 inputColor = layerAt(u_input, pixel, u_size, false, false);
  if (u_operation == 0) { color = inputColor; return; }
  if (u_isolated) inputColor = vec4(0.0);
  float weight = u_hasMask ? layerAt(u_mask, pixel, u_size, false, false).r : 1.0;
  float chosen = 1.0;
  if (u_hasSelect) {
    vec3 encoded = layerAt(u_owner, pixel, u_size, false, false).rgb;
    ivec3 bytes = ivec3(floor(encoded * 255.0 + 0.5));
    int id = bytes.r + bytes.g * 256 + bytes.b * 65536;
    int rowWidth = textureSize(u_selected, 0).x;
    chosen = texelFetch(u_selected, ivec2(id % rowWidth, id / rowWidth), 0).r;
    weight *= chosen;
  }
  if (u_depthMask) {
    float n = u_hasDepth ? depthAt(pixel) : 1.0;
    float z = mix(u_depthRange.x, u_depthRange.y, n);
    float edge = min(z - u_depthWindow.x, u_depthWindow.y - z);
    float a = u_depthWindow.z > 0.0 ? clamp(edge / u_depthWindow.z, 0.0, 1.0) : step(0.0, edge);
    weight *= n >= 1.0 ? (u_background ? 1.0 : 0.0) : (u_depthInvert ? 1.0 - a : a);
  }
  if (u_effectProbe == 2) {
    ivec2 cell = ivec2(0);
    int status = u_layerProjected ? projectedCellAt(pixel, cell) : 0;
    float alpha = u_layerProjected ? (status == 3 ? projectedTexel(cell).a : 0.0) :
      guidedLayerAt(u_source, pixel, u_size, u_layerDest, u_layerRegion, u_layerTopDown, u_linear).a;
    if (!u_layerProjected) cell.x = int(round(weight * u_opacity * 255.0));
    color = vec4(vec2(cell), float(status + (chosen > 0.0 ? 4 : 0)), alpha * weight * u_opacity * 255.0) / 255.0;
    return;
  }
  if (u_operation == 1) {
    if (u_layer) weight *= guidedLayerAt(u_source, pixel, u_size, u_layerDest, u_layerRegion, u_layerTopDown, u_linear).a;
    if (u_volume) {
      float norm = depthAt(pixel);
      if (norm >= 1.0) weight = 0.0;
      else {
        float depth = mix(u_depthRange.x, u_depthRange.y, norm);
        vec3 position = worldAt(pixel, depth);
        float d = length((position - u_volumeAt) / u_extent);
        weight *= u_volumeFeather > 0.0 ? clamp((1.0 - d) / u_volumeFeather, 0.0, 1.0) : step(d, 1.0);
      }
    }
    if (u_hasRect) {
      vec2 edges = min(pixel - u_rect.xy, u_rect.xy + u_rect.zw - pixel);
      float edge = min(edges.x, edges.y);
      weight *= u_feather > 0.0 ? clamp(edge / u_feather, 0.0, 1.0) : step(0.0, edge);
    }
    color = vec4(u_enabled ? (u_invert ? 1.0 - weight : weight) * u_opacity : 0.0);
    return;
  }
  if (u_operation == 17) {
    ivec2 site = ivec2(pixel), size = ivec2(u_size);
    ivec4 row = ivec4(texelFetch(u_rows, ivec2(0, site.y), 0));
    ivec2 state = ivec2(texelFetch(u_rows, ivec2(1, site.y), 0).xy);
    ivec2 local = site - ivec2(0, state.x);
    ivec2 donor = (local / row.zw) * row.zw + ivec2(0, state.x) + row.xy;
    if (u_wrap) donor = ivec2(mod(vec2(donor), u_size));
    vec4 scheduled = vec4(0.0);
    if (all(greaterThanEqual(donor, ivec2(0))) && all(lessThan(donor, size))) {
      ivec2 extent = textureSize(u_source, 0);
      ivec2 at = ((2 * donor + 1) * extent) / (2 * size);
      if (!u_scheduleIndexed) at.y = extent.y - 1 - at.y;
      scheduled = texelFetch(u_source, at, 0);
      if (u_scheduleIndexed) {
        int slot = int(floor(scheduled.r * 255.0 + 0.5));
        int coverage = int(floor(scheduled.a * 255.0 + 0.5));
        ivec4 swatch = ivec4(floor(texelFetch(u_schedulePalette, ivec2(slot, state.y), 0) * 255.0 + 0.5));
        int alpha = (coverage * swatch.a + 127) / 255;
        scheduled = vec4(vec3((swatch.rgb * alpha + 127) / 255), float(alpha)) / 255.0;
      }
    }
    weight *= u_opacity;
    if (u_over) {
      scheduled *= weight;
      color = scheduled + inputColor * (1.0 - scheduled.a);
    } else color = mix(inputColor, scheduled, weight);
    color = floor(color * 255.0 + .50001) / 255.0;
    return;
  }
  if (u_operation == 18) {
    vec3 uv = texelFetch(u_rows, ivec2(pixel), 0).rgb;
    vec4 addressed = uv.z > 0.0 ? textureAddress(uv.xy) * uv.z : vec4(0.0);
    weight *= u_opacity;
    if (u_over) {
      addressed *= weight;
      color = addressed + inputColor * (1.0 - addressed.a);
    } else color = mix(inputColor, addressed, weight);
    color = floor(color * 255.0 + .50001) / 255.0;
    return;
  }
  if (u_operation == 6) {
    vec4 previous = u_hasHistory ? layerAt(u_history, pixel, u_size, false, u_budgetLinear) : vec4(0.0);
    if (u_captureHistory) {
      vec4 fresh = inputColor * weight;
      color = u_hold && previous.a > 0.0 ? previous :
        min(vec4(1.0), fresh + floor(previous * u_decay * (1.0 - fresh.a) * 255.0 + .00001) / 255.0);
    } else {
      vec4 sampleColor = previous * (chosen * u_opacity);
      color = sampleColor + inputColor * (1.0 - sampleColor.a);
    }
    return;
  }
  if (u_operation == 7) {
    if (u_captureHistory) {
      vec4 previous = vec4(0.0);
      if (u_hasHistory) {
        vec2 local = pixel - u_feedbackPivot;
        float c = u_feedbackTransform.x, s = u_feedbackTransform.y;
        vec2 field = u_blockSize > 0.0 ? (floor(pixel / u_blockSize) + .5) * u_blockSize : pixel;
        vec2 sampleAt = u_feedbackPivot + vec2(c * local.x + s * local.y, -s * local.x + c * local.y)
          - u_offset - u_amplitude * sin(field.yx * u_frequency + u_phase);
        if (all(greaterThanEqual(sampleAt, vec2(0.0))) && all(lessThan(sampleAt, u_size)))
          previous = layerAt(u_history, sampleAt, u_size, false, u_feedbackLinear);
      }
      vec4 fresh = u_layer ? guidedLayerAt(u_source, pixel, u_size, u_layerDest, u_layerRegion, u_layerTopDown, u_linear)
        : layerAt(u_source, pixel, u_size, false, false);
      float gain = weight * u_gain;
      if (u_hasThreshold && fresh.a > 0.0) {
        float amount = max(fresh.r, max(fresh.g, fresh.b)) / fresh.a;
        gain *= clamp((amount - u_threshold.x) / (u_threshold.y - u_threshold.x), 0.0, 1.0);
      }
      fresh *= gain;
      color = min(vec4(1.0), fresh + floor(previous * u_decay * (1.0 - fresh.a) * 255.0 + .00001) / 255.0);
    } else {
      vec4 signal = layerAt(u_history, pixel, u_size, false, u_budgetLinear) * u_opacity * (u_displayMask ? weight : 1.0);
      color.a = signal.a + inputColor.a * (1.0 - signal.a);
      color.rgb = min(vec3(color.a), signal.rgb + inputColor.rgb * (u_add ? 1.0 : 1.0 - signal.a));
    }
    return;
  }
  if (u_operation == 14) {
    if (u_captureHistory) {
      color = inputColor * chosen;
    } else {
      vec4 donor = layerAt(u_history, pixel, u_size, false, u_budgetLinear);
      if (u_hasAuxMask) weight *= layerAt(u_auxMask, pixel, u_size, false, false).r;
      color = u_hasSelect && donor.a <= 0.0 ? inputColor : mix(inputColor, donor, weight * u_opacity);
    }
    return;
  }
  if (u_operation == 15) {
    color = inputColor;
    if (!u_hasHistory) return;
    vec2 origin = u_blockMemory ? u_blockRect.xy : vec2(0.0);
    vec2 edge = u_blockMemory ? u_blockRect.zw : u_size;
    if (any(lessThan(pixel, origin)) || any(greaterThanEqual(pixel, edge))) return;
    if (u_blockMemory && tileDue(pixel - origin, u_blockTiles, u_blockCycle)) return;
    vec2 block = origin + floor((pixel - origin) / u_flowBlock) * u_flowBlock;
    vec2 center = block + min(u_flowBlock, edge - block) * .5;
    vec2 maskPixel = u_blockMemory ? center : pixel;
    float keep = u_hasAuxMask ? 1.0 - layerAt(u_auxMask, maskPixel, u_size, false, false).r : 1.0;
    if (keep <= 0.0) return;
    bool held = u_blockMemory && u_hasBlockHold && layerAt(u_blockHold, center, u_size, false, false).r > .5;
    float amount = keep;
    vec2 donor = pixel;
    if (!held) {
      if (u_decay <= 0.0 || (u_needsRawMotion && !u_hasFlow)) return;
      vec2 offset = u_flowVelocity * u_smearElapsed;
      amount *= u_decay;
      if (u_hasFlow) {
        vec4 flow = layerAt(u_source, center, u_size, u_rawMotion, false);
        if (flow.a <= 0.0 || flow.b <= 0.0) return;
        if (u_rawMotion) {
          offset += flow.rg * u_flowScale * (u_motionPerFrame ? 1.0 : u_smearElapsed);
        } else {
          vec2 bytes = floor(flow.rg / flow.a * 255.0 + .5);
          vec2 velocity = u_flowVelocity + max(vec2(-1.0), (bytes - 128.0) / 127.0) * u_flowScale;
          offset = velocity * u_smearElapsed;
        }
        amount *= flow.b;
      }
      donor -= offset;
      if (any(lessThan(donor, origin)) || any(greaterThanEqual(donor, edge))) return;
    }
    vec2 site = u_captureHistory ? donor : pixel;
    if (u_blockMemory) {
      vec2 scale = vec2(textureSize(u_history, 0)) / u_size;
      vec2 first = ceil(origin * scale - .5) + .5;
      vec2 last = ceil(edge * scale - .5) - .5;
      if (any(greaterThan(first, last))) return;
      site = clamp(site * scale, first, last) / scale;
    }
    vec4 old = layerAt(u_history, site, u_size, false, u_budgetLinear);
    if (u_captureHistory) {
      vec4 delta = (old - inputColor) * (amount * 255.0);
      color = inputColor + sign(delta) * floor(abs(delta) + .00001) / 255.0;
    } else color = floor(mix(inputColor, old, weight * u_opacity) * 255.0 + .50001) / 255.0;
    return;
  }
  if (u_operation == 16) {
    vec4 bank = layerAt(u_history, pixel, u_size, false, u_budgetLinear);
    color = floor(mix(inputColor, bank, weight * u_opacity) * 255.0 + .50001) / 255.0;
    return;
  }
  weight *= u_opacity;
  color = inputColor;
  if (weight <= 0.0) return;
  if (u_operation == 19) {
    vec2 center = vec2(pos.x, int(u_passSize.y) - 1 - pos.y) + .5;
    vec4 overlay = windowPixel(center) * weight;
    color = floor((overlay + inputColor * (1.0 - overlay.a)) * 255.0 + .50001) / 255.0;
  } else if (u_operation == 2) {
    if (inputColor.a <= 0.0) return;
    vec3 lookup = (clamp(inputColor.rgb / inputColor.a, 0.0, 1.0) * (u_cubeSize - 1.0) + 0.5) / u_cubeSize;
    color.rgb = mix(inputColor.rgb, texture(u_cube, lookup).rgb * inputColor.a, weight);
  } else if (u_operation == 5) {
    vec4 over = u_layerProjected ? projectedLayerAt(pixel) :
      u_layer ? guidedLayerAt(u_source, pixel, u_size, u_layerDest, u_layerRegion, u_layerTopDown, u_linear) :
        layerAt(u_source, pixel, u_size, false, false);
    over *= weight;
    color.a = over.a + inputColor.a * (1.0 - over.a);
    color.rgb = min(vec3(color.a), over.rgb + inputColor.rgb * (u_add ? 1.0 : 1.0 - over.a));
  } else {
    vec2 sourcePixel = pixel;
    vec3 tint = vec3(0.0);
    if (u_operation == 3) {
      if (u_reflectX) sourcePixel.x = 2.0 * u_line - sourcePixel.x;
      else sourcePixel.y = 2.0 * u_line - sourcePixel.y;
    } else {
      if (u_scanlines) {
        vec4 transform = texelFetch(u_rows, ivec2(0, int(pixel.y)), 0);
        vec4 signal = texelFetch(u_rows, ivec2(1, int(pixel.y)), 0);
        if (signal.a < 0.0) {
          if (!u_over) color = inputColor * (1.0 - weight);
          return;
        }
        if (signal.a > 0.0) sourcePixel.y = signal.a - 0.5;
        vec2 pivot = u_size * 0.5;
        sourcePixel = (sourcePixel - pivot) * transform.zw + pivot + transform.xy;
        tint = signal.rgb / 255.0;
      }
      sourcePixel += u_offset + u_amplitude * sin(pixel.yx * u_frequency + u_phase);
      if (u_wrap) sourcePixel = mod(sourcePixel, u_size);
    }
    if (!(all(greaterThanEqual(sourcePixel, vec2(0.0))) && all(lessThan(sourcePixel, u_size)))) return;
    if (u_rejectDepth) {
      if (!u_hasDepth) return;
      float a = depthAt(pixel), b = depthAt(floor(sourcePixel) + 0.5);
      bool aSky = a >= 1.0, bSky = b >= 1.0;
      if (aSky != bSky || (!aSky && abs(a - b) * (u_depthRange.y - u_depthRange.x) > u_depthThreshold)) return;
    }
    vec4 sampled = layerAt(u_source, sourcePixel, u_size, false, false);
    sampled.rgb = clamp(sampled.rgb + tint * sampled.a, vec3(0.0), vec3(sampled.a));
    if (u_over) {
      sampled *= weight;
      color = sampled + inputColor * (1.0 - sampled.a);
    } else color = mix(inputColor, sampled, weight);
  }
}`,vx=`#version 300 es
precision highp float;
precision highp int;
uniform sampler2D u_current, u_previous, u_pulse, u_masks[8];
uniform vec2 u_size, u_work;
uniform bool u_first, u_hasPulse;
uniform int u_rules, u_masked[8];
uniform vec4 u_rects[8];
uniform ivec4 u_cycle;
uniform ivec3 u_tiles;
out vec4 color;
${Ui}
${P0}

bool inside(vec2 p, vec4 rect) {
  return all(greaterThanEqual(p, rect.xy)) && all(lessThan(p, rect.xy + rect.zw));
}

void main() {
  vec2 pixel = vec2(gl_FragCoord.x, u_work.y - gl_FragCoord.y) * u_size / u_work;
  vec4 fresh = layerAt(u_current, pixel, u_size, false, false);
  if (u_first) { color = fresh; return; }
  float weight = u_hasPulse ? layerAt(u_pulse, pixel, u_size, false, false).r : 0.0;
  if (tileDue(pixel, u_tiles, u_cycle)) weight = 1.0;
  ${Array.from({length:8},(e,t)=>`
  if (u_rules > ${t} && weight < 1.0 && inside(pixel, u_rects[${t}]))
    weight = max(weight, u_masked[${t}] != 0 ? layerAt(u_masks[${t}], pixel, u_size, false, false).r : 1.0);`).join("")}
  vec4 old = layerAt(u_previous, pixel, u_size, false, false);
  color = floor(mix(old, fresh, weight) * 255.0 + .50001) / 255.0;
}`;function C0(e,{api:t,program:r,resources:a,target:i,textureUnit:n,fullscreen:s,maxSize:o,drawLighting:l}){let f=r(mx),c=i(),d=a.texture(),u=a.texture(),m=a.texture(),g=a.texture(),p=a.allocate("Texture"),v=[],x=[],b=a.texture(),y=Cu(e,a,n,6,11),_=z0(e,{program:r,target:i,textureUnit:n,fullscreen:s}),A=t.history({release:B=>x.push(B),releaseAge:B=>B.dispose()}),w,k,T,R;e.activeTexture(e.TEXTURE4),e.bindTexture(e.TEXTURE_3D,p),e.texParameteri(e.TEXTURE_3D,e.TEXTURE_MIN_FILTER,e.LINEAR),e.texParameteri(e.TEXTURE_3D,e.TEXTURE_MAG_FILTER,e.LINEAR);for(let B of[e.TEXTURE_WRAP_S,e.TEXTURE_WRAP_T,e.TEXTURE_WRAP_R])e.texParameteri(e.TEXTURE_3D,B,e.CLAMP_TO_EDGE);e.texImage3D(e.TEXTURE_3D,0,e.RGBA8,1,1,1,0,e.RGBA,e.UNSIGNED_BYTE,new Uint8Array(4)),e.activeTexture(e.TEXTURE0);function h(B,z,M,S){let I=M*S,D=new Uint8Array(I*4);return Object.fromEntries([...B.captures].map(([L,P])=>{e.bindFramebuffer(e.READ_FRAMEBUFFER,z.get(L).framebuffer),e.readBuffer(e.COLOR_ATTACHMENT0),e.readPixels(0,0,M,S,e.RGBA,e.UNSIGNED_BYTE,D);let j=P==="mask"?1:4,U=new Uint8Array(I*j);for(let O=0,q=0;O<S;O++)for(let W=0;W<M;W++,q++){let Y=((S-1-O)*M+W)*4;if(P==="mask")U[q]=D[Y];else{let K=D[Y+3];if(U[q*4+3]=K,K)for(let ae=0;ae<3;ae++)U[q*4+ae]=Math.min(255,Math.round(255*D[Y+ae]/K))}}return[L,{kind:P,width:M,height:S,channels:j,data:U}]}))}function E(B,z,M,{width:S,height:I},D,L){T??(T=r(vx)),e.activeTexture(e.TEXTURE0);let P=x.pop()??i();P.resize(S,I),n(0,z.textures[0]),n(1,(B.value??z).textures[0]),n(10,(M.get(B.pulse)??z).textures[0]);let j=new Int32Array(8),U=new Int32Array(8),O=new Float32Array(32);for(let Y=0;Y<j.length;Y++){let K=B.regions[Y],ae=M.get(K?.mask);j[Y]=Y+2,n(j[Y],(ae??z).textures[0]),U[Y]=+!!ae,O.set(K?.rect??[0,0,D,L],Y*4)}let{cycle:q,tiles:W}=M0(B.grid,D);return s(T,P.framebuffer,S,I,{u_current:0,u_previous:1,u_pulse:10,u_masks:j,u_size:[D,L],u_work:[S,I],u_first:B.first,u_hasPulse:!!B.pulse,u_rules:B.regions.length,u_masked:U,u_rects:O,u_cycle:q,u_tiles:W}),P}function F(B,z,M,S,I,D,L){if(M.captures.size*S*I>4194304)throw new RangeError("WebGL render graph capture exceeds its readback budget");let P=t.resources?.(M,S,I),j=z.interfaceTime??z.time??B.lookSnapshot?.time??0,U=z.effectPixel,O=U&&t.effectProbe(B,U,S,I,j,"webgl"),q=O&&new Uint8Array(4),W=O&&U.map(re=>re+.5);O&&(R??(R=i()),R.resize(1,1));function Y(re,V,Z){return e.bindFramebuffer(e.READ_FRAMEBUFFER,re),e.readBuffer(e.COLOR_ATTACHMENT0),e.readPixels(V,Z,1,1,e.RGBA,e.UNSIGNED_BYTE,q),Array.from(q)}c.resize(S,I);let K,ae,te,pe;L(B,{...z,...M.needsCamera&&gc(z,re=>{ae=re}),...M.needsDepth&&{[Gi](re,V,Z){te=V,pe=Z.depthRange,z[Gi]?.(re,V,Z)}},[Ta]:M.needsOwner?Object.assign((re,V,Z,H)=>{K={world:re,texture:V,depth:Z,view:H}},{depth:M.needsDepth}):void 0},S,I,c.framebuffer),K?.depth&&(te=K.depth,pe=K.view.depthRange),D||(e.canvas.width!==S&&(e.canvas.width=S),e.canvas.height!==I&&(e.canvas.height=I));for(let re of[e.BLEND,e.DEPTH_TEST,e.CULL_FACE,e.SCISSOR_TEST,e.STENCIL_TEST])e.disable(re);e.colorMask(!0,!0,!0,!0),e.activeTexture(e.TEXTURE4),e.bindTexture(e.TEXTURE_3D,p);let oe=new Map([["scene",c]]),$=v.slice(),ne=new Map;if(O&&K){n(3,K.texture),s(f,R.framebuffer,1,1,{u_effectProbe:1,u_effectPoint:W,u_owner:3,u_cube:4,u_size:[S,I],u_passSize:[1,1]});let[re,V,Z]=Y(R.framebuffer,0,0);O.setReceiver(K.world,re+256*V+65536*Z)}let G=A.begin(M,{source:z.renderHistoryKey??B,w:S,h:I,time:j,camera:ae,reset:z.resetRenderHistory}),J=!1;if(M.passes.some(re=>re.enabled&&re.effect)&&K){let re=t.ownerGroups(K.world),V=Math.min(2048,o),Z=Math.ceil(re.length/V),H=new Uint8Array(V*Z*4);for(let Q=0;Q<re.length;Q++)H[Q*4]=re[Q]&255,H[Q*4+1]=re[Q]>>>8&255,H[Q*4+2]=re[Q]>>>16&255,H[Q*4+3]=re[Q]>>>24;n(9,b),e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,V,Z,0,e.RGBA,e.UNSIGNED_BYTE,H),J=!0}let X;for(let[re,V]of M.passes.entries()){let Z=oe.get(V.input)??c,H=O?.effect(V);if(H&&!V.enabled&&O.note(V,H),(!V.enabled||!K&&(V.type==="history"||(V.type==="frameAge"||V.bank)&&V.select))&&V.type!=="mask")oe.set(V.id,Z);else{let Q=$.pop()??i();v.includes(Q)||v.push(Q),Q.resize(S,I);let Se=V.type==="feedback",ge=V.type==="motionSmear",xe=Se||ge||V.type==="history"?G(V):null,ye=V.motion&&t.motionRaster(V,z.renderGraphInputs,S,I),Te=oe.get(V.mask),Fe=V.type==="grade"&&t.cube(V),Re=V.enabled&&V.layer&&(!Se||xe.capture)&&t.layer(V,S,I,B,j,ae,e,z.time,z.renderGraphInputs,l),Oe=V.window&&V.opacity&&t.windowFrame(V.window,{world:B,time:j,sceneTime:z.time,width:S,height:I,camera:ae}),je=Oe&&oe.get(V.window.sourceMask),de=t.rowTable(V.rows,S,I,j,V.rowEdits),Ue=V.schedule&&t.scheduleTable(V.schedule,S,I,j),Ce=V.indices!==void 0&&t.indexedSchedule(V,z.renderGraphInputs,Ue),ke=V.enabled&&K&&V.select&&JSON.stringify(V.select),_e=V.opacity*(V.layer&&!Se?Re?.opacity??0:1);if(Re?.gpu)n(1,Re.gpu.texture);else if(Re){if(Re.w>o||Re.h>o)throw new RangeError("Render graph layer exceeds the WebGL texture size limit");n(1,u),e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,Re.w,Re.h,0,e.RGBA,e.UNSIGNED_BYTE,Re.data)}else if(Ce){if(Ce.w>o||Ce.h>o)throw new RangeError("Raster schedule indices exceed the WebGL texture size limit");n(1,u),e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,Ce.w,Ce.h,0,e.RGBA,e.UNSIGNED_BYTE,Ce.data),n(10,g);let tt=Ue.paletteSize;e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,tt,Ue.paletteData.length/(tt*4),0,e.RGBA,e.UNSIGNED_BYTE,Ue.paletteData)}else ye?(n(1,u),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,S,I,0,e.RGBA,e.FLOAT,ye)):n(1,(oe.get(Oe?.source??V.source??V.field)??c).textures[0]);if(Fe&&Fe!==w&&(e.activeTexture(e.TEXTURE4),e.texImage3D(e.TEXTURE_3D,0,e.RGBA8,Fe.size,Fe.size,Fe.size,0,e.RGBA,e.UNSIGNED_BYTE,Fe.data),w=Fe),ke&&ke!==X){if(!ne.has(ke)){let Xe=t.selection(K.world,V.select),ut=Math.min(2048,o),ie=Math.ceil(Xe.length/ut),Pe=new Uint8Array(ut*ie);Pe.set(Xe),ne.set(ke,{width:ut,height:ie,data:Pe})}let{width:tt,height:Ve,data:Ke}=ne.get(ke);n(5,d),e.texImage2D(e.TEXTURE_2D,0,e.R8,tt,Ve,0,e.RED,e.UNSIGNED_BYTE,Ke),X=ke}n(0,Z.textures[0]),n(2,(Te??c).textures[0]),n(3,K?.texture??c.textures[0]),n(5,ke?d:c.textures[0]),n(6,te??c.textures[0]);let me=V.address&&t.addressRaster(V,z.renderGraphInputs,S,I),Ne=me||(Ue?.registers??de);n(8,Ne?m:(je??c).textures[0]),Ne&&e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,me?S:2,I,0,e.RGBA,e.FLOAT,Ne);let st={...y(Re,K?.depth&&{texture:te,range:pe},te??c.textures[0]),u_input:0,u_source:1,u_mask:2,u_owner:3,u_cube:4,u_selected:5,u_size:[S,I],u_passSize:[S,I],u_effectProbe:0,u_operation:V.window&&!Oe?0:V.operation,...Oe&&{u_windowCrop:Oe.crop,u_windowDest:Oe.dest,u_windowLine:Oe.line,u_windowInk:Oe.ink?.rgba.map(tt=>tt/255)??[0,0,0,0],u_windowBorder:Oe.ink?.border??0,u_windowLeader:Oe.leader,u_windowLinear:Oe.linear,u_windowHasSourceMask:!!je,u_auxMask:8},u_opacity:_e,u_enabled:V.enabled,u_hasMask:!!Te,u_hasSelect:!!ke,u_hasGroups:J,u_packedDepth:!!K?.depth,u_depthMask:!!V.depth,u_depthInvert:V.depth?.invert??!1,u_background:V.depth?.background??!1,u_depthWindow:V.depth?[V.depth.near,V.depth.far,V.depth.feather]:[0,1,0],u_displayMask:V.displayMask??!1,u_budgetLinear:V.budget?.filter==="linear",u_hasRect:!!V.rect,...V.rect&&{u_rect:V.rect,u_feather:V.feather},u_invert:V.invert??!1,u_cubeSize:Fe?.size??1,u_depth:6,u_history:7,u_blockHold:0,u_volume:!!(V.volume&&te&&ae),u_layerProjected:!!(V.projection&&Re),u_rows:8,u_scanlines:!!de,u_isolated:V.isolated??!1,u_wrap:V.schedule?.wrap??V.wrap??!1,u_over:V.blend==="over",u_addressLinear:V.address?.filter==="linear",u_addressEdges:V.address?.edges??[0,0],u_scheduleIndexed:!!Ce,u_schedulePalette:Ce?10:0,u_rejectDepth:V.depthThreshold!==void 0,u_hasDepth:!!(te&&(!V.projection||ae)),u_depthThreshold:V.depthThreshold??0,u_depthRange:pe??[0,1],...(V.volume||V.projection)&&te&&ae&&{u_eye:ae.eye,u_view:ae.view,u_projectionScale:[ae.tangent*ae.aspect,ae.tangent],u_ortho:ae.ortho},...V.volume&&{u_volumeAt:V.volume.at,u_extent:V.volume.extent,u_volumeFeather:V.volume.feather},...V.projection&&{u_chartOrigin:V.projection.origin,u_chartU:V.projection.u,u_chartV:V.projection.v,u_chartNormal:V.projection.normal,u_chartBounds:V.projection.bounds,u_chartReach:V.projection.reach},u_layer:!!Re,...Re&&{u_layerDest:Re.dest,u_layerTopDown:!Re.gpu,u_layerRegion:Re.gpu?.region??[0,0,Re.w,Re.h]},u_linear:Re?.filter==="linear",u_add:(Se?V.blend:Re?.blend??V.blend)==="add",u_reflectX:V.axis==="x",u_line:V.line??(V.axis==="x"?S:I)*.5,...V.offset&&{u_offset:V.offset,u_amplitude:V.amplitude,u_frequency:2*Math.PI/V.period,u_phase:2*Math.PI*((V.phase+j*V.rate)%1)}};if(H&&V.enabled)if(Re){s(f,R.framebuffer,1,1,{...st,u_effectProbe:2,u_effectPoint:W,u_passSize:[1,1]});let[tt,Ve,Ke,Xe]=Y(R.framebuffer,0,0);O.note(V,H,{selected:!!(Ke&4),status:Ke&3,cell:[tt,Ve],alpha:Xe,gate:H.kind==="particles"?tt/255:void 0,raster:Re,camera:ae})}else O.note(V,H);if(V.effect)n(9,J?b:c.textures[0]),_(V,P.passes[re],Q,st,S,I,j,Z.textures[0]);else if(V.bank){let tt=G(V),Ve=tt.capture?E(tt,oe.get(V.source),oe,P.passes[re],S,I):tt.value;tt.save(Ve),n(0,Z.textures[0]),n(2,(Te??c).textures[0]),n(3,K?.texture??c.textures[0]),n(5,ke?d:c.textures[0]),n(6,te??c.textures[0]),n(7,Ve.textures[0]),s(f,Q.framebuffer,S,I,st)}else if(V.type==="frameAge"){let tt=G(V);if(tt.capture){let Xe=P.passes[re];e.activeTexture(e.TEXTURE0);let ut=tt.spare??i();ut.resize(Xe.width,Xe.height),n(0,oe.get(V.source).textures[0]),n(7,c.textures[0]),s(f,ut.framebuffer,Xe.width,Xe.height,{...st,u_passSize:[Xe.width,Xe.height],u_captureHistory:!0,u_hasMask:!1,u_depthMask:!1,u_hasAuxMask:!1,u_auxMask:8}),tt.save(ut)}let Ve=V.regions.flatMap(Xe=>{let ut=tt.sample(Xe);return ut?[{stamp:ut,mask:oe.get(Xe.mask)}]:[]});Ve.length>1&&(e.activeTexture(e.TEXTURE0),k??(k=i()),k.resize(S,I));let Ke=Z;for(let[Xe,{stamp:ut,mask:ie}]of Ve.entries()){let Pe=(Ve.length-Xe)%2?Q:k;n(0,Ke.textures[0]),n(7,ut.textures[0]),n(8,(ie??c).textures[0]),s(f,Pe.framebuffer,S,I,{...st,u_captureHistory:!1,u_hasAuxMask:!!ie,u_auxMask:8}),Ke=Pe}Ve.length||(n(0,Z.textures[0]),n(7,c.textures[0]),s(f,Q.framebuffer,S,I,{...st,u_operation:0}))}else if(xe){let tt=ge?xe.sampleElapsed:0,Ve=tt>0&&(!V.motion||ye)?2**(-tt/V.halfLife):0,Ke=ge&&oe.get(V.hold),Xe=Ve>0||tt>0&&!!Ke;if(ge){let ie=oe.get(V.refresh),Pe=xe.blocks,ue=Pe?.rect??[0,0,S,I],{cycle:ee,tiles:ve}=M0(Pe?.grid,ue[2]-ue[0]);n(8,(ie??c).textures[0]),n(10,(Ke??c).textures[0]),Object.assign(st,{u_auxMask:8,u_hasAuxMask:!!ie,u_hasFlow:!!(V.field||ye),u_needsRawMotion:!!V.motion,u_blockMemory:!!Pe,u_blockHold:10,u_hasBlockHold:!!Ke,u_blockRect:ue,u_blockCycle:ee,u_blockTiles:ve,u_rawMotion:!!ye,u_motionPerFrame:V.units==="pixels/frame",u_flowScale:V.direction==="backward"?V.fieldScale.map(Le=>-Le):V.fieldScale,u_flowVelocity:V.velocity,u_flowBlock:V.blockSize,u_smearElapsed:tt,u_decay:Ve})}let ut=xe.value;if(xe.capture){e.activeTexture(e.TEXTURE0),ut=x.pop()??i();let ie=P?.passes[re]??{width:S,height:I};ut.resize(ie.width,ie.height),n(0,Z.textures[0]),n(7,xe.value?.textures[0]??c.textures[0]);let Pe=Se&&t.feedbackMotion(V,j,xe.decay>0?xe.elapsed:0,S,I);s(f,ut.framebuffer,ie.width,ie.height,{...st,u_passSize:[ie.width,ie.height],u_captureHistory:!0,u_hasHistory:ge?Xe:!!xe.value&&(!Se||xe.decay>0),u_hold:V.mode==="hold",u_decay:ge?Ve:Se||V.mode==="persistence"?xe.decay:0,...Pe&&{u_feedbackTransform:Pe.transform,u_feedbackPivot:Pe.pivot,u_offset:Pe.offset,u_amplitude:Pe.wave,u_frequency:Pe.frequency,u_phase:Pe.theta,u_blockSize:Pe.blockSize,u_feedbackLinear:V.filter==="linear",u_gain:V.gain*(V.layer?Re?.opacity??0:1),u_hasThreshold:!!V.threshold,u_threshold:V.threshold??[0,1]}}),xe.save(ut)}n(7,ut.textures[0]),s(f,Q.framebuffer,S,I,{...st,u_captureHistory:!1,u_hasHistory:!ge||Xe})}else n(7,c.textures[0]),s(f,Q.framebuffer,S,I,st);oe.set(V.id,Q)}for(let Q of V.dependencies)if(M.lastUse.get(Q)===re){let Se=oe.get(Q);oe.delete(Q),Se!==c&&![...oe.values()].includes(Se)&&$.push(Se)}}M.captures.size&&z[Du](h(M,oe,S,I)),O&&z[Iu]?.(O.finish(Y(c.framebuffer,U[0],I-1-U[1]),Y(oe.get(M.output).framebuffer,U[0],I-1-U[1]))),n(0,oe.get(M.output).textures[0]),s(f,D,S,I,{u_operation:0,u_effectProbe:0,u_cube:4,u_size:[S,I],u_passSize:[S,I]})}return Object.assign(F,{reset:A.clear})}var bx=`#version 300 es
void main() {
  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}`,gx=(e,t)=>`#version 300 es
precision highp float;
precision highp int;
uniform highp isampler2D u_surface;
uniform highp isampler2D u_normal;
uniform highp sampler2D u_palette;
uniform ivec2 u_size;
uniform ivec4 u_sources[${e}];
uniform ivec2 u_settings[${e}];
uniform int u_count, u_ambient, u_bands;
uniform bool u_shadows;
out vec4 outColor;

// Same rational boundary traversal and integer energy arithmetic as PixelLighting.render.
bool blocked(ivec2 p, int z, ivec3 delta) {
  ivec2 distance = abs(delta.xy), direction = sign(delta.xy);
  if (all(equal(distance, ivec2(0)))) return false;
  ivec2 next = ivec2(8);
  const int infinity = 2147483647;
  for (int step = 0; step < ${t}; ++step) {
    int tx = distance.x == 0 ? infinity : next.x * distance.y;
    int ty = distance.y == 0 ? infinity : next.y * distance.x;
    int numerator = tx <= ty ? next.x : next.y;
    int denominator = tx <= ty ? distance.x : distance.y;
    if (numerator >= denominator) return false;
    if (tx <= ty) { p.x += direction.x; next.x += 16; }
    if (ty <= tx) { p.y += direction.y; next.y += 16; }
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, u_size))) return false;
    if (texelFetch(u_surface, p, 0).b > z + delta.z * numerator / denominator + 1) return true;
  }
  return false;
}

void main() {
  ivec2 p = ivec2(int(gl_FragCoord.x), u_size.y - 1 - int(gl_FragCoord.y));
  ivec3 surface = texelFetch(u_surface, p, 0).rgb;
  if (surface.r == 0) { outColor = vec4(0); return; }
  ivec3 n = texelFetch(u_normal, p, 0).rgb;
  n.y = -n.y;
  ivec3 position = ivec3(p * 16 + 8, surface.g);
  int energy = u_ambient;
  for (int i = 0; i < ${e}; ++i) {
    if (i >= u_count || energy >= 256) break;
    ivec3 d = u_sources[i].xyz - position;
    int radius = u_sources[i].w, strength = u_settings[i].x;
    if (strength == 0 || d.z <= 0 || max(max(abs(d.x), abs(d.y)), d.z) >= radius) continue;
    int squared = d.x*d.x + d.y*d.y + d.z*d.z;
    int cosine = n.x*d.x + n.y*d.y + n.z*d.z;
    if (cosine <= 0 || squared >= radius * radius) continue;
    int distance = int(sqrt(float(squared)));
    // Correct a floating-point sqrt rounded across a perfect-square boundary.
    if (distance * distance > squared) --distance;
    if ((distance + 1) * (distance + 1) <= squared) ++distance;
    int facing = min(256, cosine * 4 / distance);
    int fade = (radius - distance) * 256 / radius;
    int power = strength * facing * fade / 65536;
    if (power > 0 && (!u_shadows || u_settings[i].y == 0 || !blocked(p, surface.g, d))) energy += power;
  }
  int band = (min(energy, 256) * (u_bands - 1) + 128) / 256;
  outColor = texelFetch(u_palette, ivec2(band, surface.r - 1), 0);
}`;function Vo(e,t,r){if(!e?.texStorage2D||!t?.frame)throw new TypeError("Pixel lighting needs WebGL2 and KIT.pixelLighting");let a=r??sr(e),i,n,s,o,l,f,c;try{i=a.program(bx,gx(t.maxLights,t.maxShadowSteps)),n=a.allocate("Framebuffer"),s=a.allocate("VertexArray"),o=a.texture(),l=a.texture(),f=a.texture(),c=a.texture()}catch(x){throw r||a.dispose(),x}let d,u,m,g=!1;function p(x,b){e.activeTexture(e.TEXTURE0+x),e.bindTexture(e.TEXTURE_2D,b)}function v(x,b){if(g)throw new Error("The pixel lighting pass has been disposed");let{scene:y,lights:_,ambient:A,shadows:w}=t.frame(x,b),{w:k,h:T}=y;if(e.bindFramebuffer(e.FRAMEBUFFER,n),u!==k||m!==T){if(p(0,c),e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,k,T,0,e.RGBA,e.UNSIGNED_BYTE,null),e.framebufferTexture2D(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,e.TEXTURE_2D,c,0),e.checkFramebufferStatus(e.FRAMEBUFFER)!==e.FRAMEBUFFER_COMPLETE)throw new Error("Pixel lighting framebuffer is incomplete");u=k,m=T}p(0,o),y!==d&&e.texImage2D(e.TEXTURE_2D,0,e.RGBA16I,k,T,0,e.RGBA_INTEGER,e.SHORT,y.surfaces),p(1,l),y!==d&&e.texImage2D(e.TEXTURE_2D,0,e.RGBA8I,k,T,0,e.RGBA_INTEGER,e.BYTE,y.normals),p(2,f),y!==d&&e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,y.bands,y.rows,0,e.RGBA,e.UNSIGNED_BYTE,y.colors),d=y,e.viewport(0,0,k,T);for(let h of[e.BLEND,e.CULL_FACE,e.DEPTH_TEST,e.SCISSOR_TEST,e.STENCIL_TEST,e.RASTERIZER_DISCARD])e.disable(h);let R=e.isEnabled(e.DITHER);return e.disable(e.DITHER),e.colorMask(!0,!0,!0,!0),e.bindVertexArray(s),e.useProgram(i.p),i.set({u_surface:0,u_normal:1,u_palette:2,u_size:[k,T],u_sources:_.sources,u_settings:_.settings,u_count:_.count,u_ambient:A,u_bands:y.bands,u_shadows:w}),e.drawArrays(e.TRIANGLES,0,3),R&&e.enable(e.DITHER),{w:k,h:T,texture:c,framebuffer:n,region:[0,0,k,T]}}return{draw:v,dispose(){if(!g)if(g=!0,d=void 0,r)for(let x of[c,f,l,o,s,n,i.p])a.free(x);else a.dispose()}}}var D0=`
uniform highp sampler2D u_simMasks;
uniform int u_simCount;
uniform bool u_simRelief;
uniform vec4 u_simFrom[8],u_simTo[8],u_simInk[8],u_simResponse[8];
in vec2 v_simUV;
float simMask(int i,vec2 uv,vec3 rest){
  vec4 a=u_simFrom[i],b=u_simTo[i];
  int kind=int(a.w);
  if(kind==0)return 1.;
  if(kind==3){
    if(any(lessThan(uv,vec2(0)))||any(greaterThan(uv,vec2(1))))return 0.;
    ivec2 size=ivec2(a.yz);
    vec2 xy=uv*vec2(size-1), f=fract(xy);
    ivec2 p=ivec2(xy),q=min(p+1,size-1),start=ivec2(0,int(a.x));
    float upper=mix(texelFetch(u_simMasks,start+p,0).r,texelFetch(u_simMasks,start+ivec2(q.x,p.y),0).r,f.x);
    float lower=mix(texelFetch(u_simMasks,start+ivec2(p.x,q.y),0).r,texelFetch(u_simMasks,start+q,0).r,f.x);
    return mix(upper,lower,f.y);
  }
  vec3 p=kind==1?vec3(uv,0):rest;
  vec3 dist=min(p-a.xyz,b.xyz-p);
  float d=min(min(dist.x,dist.y),kind==1?1e8:dist.z);
  return b.w>0.?smoothstep(0.,b.w,d):float(d>0.);
}
float simHeight(vec2 uv,vec3 rest){
  float height=0.;
  for(int i=0;i<8;i++){
    if(i>=u_simCount)break;
    vec4 response=u_simResponse[i];
    if(response.z!=0.&&response.w>0.)height+=response.z*response.w*simMask(i,uv,rest);
  }
  return height;
}
void simApply(vec2 uv,vec3 rest,vec3 normal,vec2 uvx,vec2 uvy,vec3 rx,vec3 ry,vec3 dx,vec3 dy,
  inout vec3 pigment,inout float roughness,inout float sheen,inout vec3 shading){
  if(u_simCount<=0)return;
  vec3 rgb=semanticLinear(pigment);
  bool painted=false;
  for(int i=0;i<8;i++){
    if(i>=u_simCount)break;
    vec4 response=u_simResponse[i], color=u_simInk[i];
    if(response.w<=0.)continue;
    float w=response.w*simMask(i,uv,rest);
    if(w<=0.)continue;
    if(color.a>0.){rgb=mix(rgb,color.rgb,w);painted=true;}
    if(response.x>=0.)roughness=mix(roughness,response.x,w);
    if(response.y>=0.)sheen=mix(sheen,response.y,w);
  }
  if(painted)pigment=semanticDisplay(rgb);
  if(!u_simRelief)return;
  vec3 a=cross(dy,normal),b=cross(normal,dx);
  float det=dot(dx,a);
  if(abs(det)<=1e-12)return;
  float fx=2.*(simHeight(uv+uvx*.25,rest+rx*.25)-simHeight(uv-uvx*.25,rest-rx*.25));
  float fy=2.*(simHeight(uv+uvy*.25,rest+ry*.25)-simHeight(uv-uvy*.25,rest-ry*.25));
  shading=normalize(shading-(a*fx+b*fy)/det);
}
`;function I0(e,t,r){let a=new Map,i;function n(o){if(i!==o){for(let l of a.values())t.free(l.texture);a.clear(),i=o}}function s(o,l,f){let c=a.get(o);if(e.activeTexture(e.TEXTURE0+r),c)e.bindTexture(e.TEXTURE_2D,c.texture);else{let d=t.texture();e.texImage2D(e.TEXTURE_2D,0,e.R8,o.width,o.height,0,e.RED,e.UNSIGNED_BYTE,o.bitmap);let u=new Float32Array(32),m=new Float32Array(32),g=new Float32Array(32);for(let[p,v]of o.layers.entries()){let x=v.mask,b=p*4;x.kind===3?u.set([x.y,x.width,x.height,3],b):x.kind&&(u.set([...x.min,x.kind],b),m.set([...x.max,x.feather],b)),v.pigment&&g.set([...v.pigment,1],b)}c={texture:d,from:u,to:m,ink:g},a.set(o,c)}if(c.state!==l){c.state=l,c.response??(c.response=new Float32Array(32));for(let[d,u]of o.layers.entries())c.response.set([u.roughness??-1,u.sheen??-1,u.relief,l.amounts[d]],d*4)}return{u_simCount:o.layers.length,u_simRelief:l.relief&&f,u_simFrom:c.from,u_simTo:c.to,u_simInk:c.ink,u_simResponse:c.response}}return{start:n,bind:s}}var B0=Symbol.for("ink-studio.spriteSurface.uvSlip"),xx=`
uniform int u_tileAlpha;
uniform bool u_tileFrontOnly,u_tileLit,u_tileMinLinear,u_tileMagLinear;
uniform float u_tileCutoff,u_tileGain,u_tileScale;
uniform vec3 u_tileLight;
uniform vec2 u_tileIntensity;
uniform ivec4 u_tileBounds,u_tileWrapRect;
uniform ivec2 u_tileWrapModes;
uniform vec2 u_tileWrapScale,u_tileWrapPhase;
uniform bool u_tileWrap;
${vc}
ivec2 tileAddress(ivec2 at,ivec4 bounds){
  if(!u_tileWrap)return clamp(at,bounds.xy,bounds.zw);
  ivec2 site=at-u_tileWrapRect.xy;
  return u_tileWrapRect.xy+ivec2(addressAxis(site.x,u_tileWrapRect.z,u_tileWrapModes.x),
    addressAxis(site.y,u_tileWrapRect.w,u_tileWrapModes.y));
}
vec4 tileTexel(ivec2 at,ivec4 bounds){
  vec4 ink=texelFetch(u_atlas,tileAddress(at,bounds),0);
  if(u_tileAlpha==1)ink.a=1.;
  return vec4(ink.rgb*ink.a,ink.a);
}
vec4 tileSample(vec2 at,bool filtered,ivec4 bounds){
  if(!filtered){
    vec4 ink=texelFetch(u_atlas,tileAddress(ivec2(floor(at)),bounds),0);
    if(u_tileAlpha==1)ink.a=1.;
    return ink;
  }
  ivec2 base=ivec2(floor(at-.5));
  vec2 f=fract(at-.5);
  vec4 ink=mix(mix(tileTexel(base,bounds),tileTexel(base+ivec2(1,0),bounds),f.x),
    mix(tileTexel(base+ivec2(0,1),bounds),tileTexel(base+1,bounds),f.x),f.y);
  return vec4(ink.a>0.?ink.rgb/ink.a:vec3(0),ink.a);
}
float tileThreshold(vec2 sampleAt){
  ivec2 p=ivec2(floor(sampleAt*u_tileScale))&3;
  const int ranks[16]=int[16](0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5);
  return (float(ranks[p.y*4+p.x])+.5)/16.;
}
vec3 tileLinear(vec3 c){
  return mix(pow((c+.055)/1.055,vec3(2.4)),c/12.92,lessThanEqual(c,vec3(.04045)));
}
vec3 tileDisplay(vec3 c){
  c=clamp(c,0.,1.);
  return mix(1.055*pow(c,vec3(1./2.4))-.055,12.92*c,lessThanEqual(c,vec3(.0031308)));
}
`,Bu=e=>[0,1,2].map(t=>-(e[t*4]*e[12]+e[t*4+1]*e[13]+e[t*4+2]*e[14])),yx=`
uniform highp sampler2DArray u_semanticAtlas;
uniform bool u_semanticOn,u_semanticLevels,u_semanticNormals,u_semanticOrtho;
uniform bool u_texelMaterial,u_texelSun;
uniform int u_semanticMax;
uniform vec4 u_semanticRect;
uniform vec3 u_semanticLight,u_semanticEye,u_semanticBack;
uniform float u_semanticScale,u_semanticStrength,u_semanticSpecular,u_semanticAmbient;
uniform float u_texelSunIntensity;
uniform bool u_scanMaterial,u_scanDaylight,u_scanCaptured;
uniform float u_scanAppearance;
uniform vec4 u_scanSourceView;
uniform vec2 u_scanAngles;
vec3 semanticLinear(vec3 c){
  return mix(pow((c+.055)/1.055,vec3(2.4)),c/12.92,lessThanEqual(c,vec3(.04045)));
}
vec3 semanticDisplay(vec3 c){
  c=clamp(c,0.,1.);
  return mix(1.055*pow(c,vec3(1./2.4))-.055,12.92*c,lessThanEqual(c,vec3(.0031308)));
}
ivec2 semanticTexel(vec2 uv,int level){
  ivec2 size=textureSize(u_semanticAtlas,level).xy;
  return clamp(ivec2(floor(.5+uv*vec2(size-1))),ivec2(0),size-1);
}
vec4 semanticRead(ivec2 xy,int channel,int level){
  return texelFetch(u_semanticAtlas,ivec3(xy,channel),level);
}
void semanticMaterial(vec2 uv,float span,out vec4 pigment,out vec4 detail,out vec3 emission,out vec4 captured,out float metalness){
  int ranks[16]=int[16](0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5);
  float lod=u_semanticLevels?clamp(log2(max(1.,span)),0.,float(u_semanticMax)):0.;
  int lo=int(floor(lod)),hi=int(ceil(lod));
  ivec2 a=semanticTexel(uv,lo),b=semanticTexel(uv,hi);
  vec4 first=semanticRead(a,0,lo),second=semanticRead(b,0,hi);
  bool chooseB=fract(lod)>=.5;
  ivec2 cell=chooseB?b:a;
  pigment=chooseB?second:first;
  pigment.a=step((float(ranks[(cell.y%4)*4+cell.x%4])+.5)/16.,pigment.a);
  vec2 covered=vec2((1.-fract(lod))*first.a,fract(lod)*second.a);
  covered/=max(1e-8,covered.x+covered.y);
  detail=semanticRead(a,1,lo)*covered.x+semanticRead(b,1,hi)*covered.y;
  vec4 emitA=semanticRead(a,2,lo),emitB=semanticRead(b,2,hi);
  emission=(semanticLinear(emitA.rgb)*covered.x+semanticLinear(emitB.rgb)*covered.y)*u_semanticStrength;
  metalness=dot(vec2(emitA.a,emitB.a),covered);
  captured=u_scanCaptured&&u_scanAppearance>0.?semanticRead(cell,3,chooseB?hi:lo):vec4(0);
}
vec3 semanticObserver(vec3 point){
  return u_semanticOrtho?u_semanticBack:normalize(u_semanticEye-point);
}
vec3 semanticFinish(vec3 pigment,vec3 normal,float roughness,float sheen,vec3 emission,vec3 world,
  vec3 irradiance,vec3 highlight,vec4 captured){
  vec3 view=semanticObserver(world);
  vec3 h=u_semanticLight+view;
  h*=inversesqrt(max(dot(h,h),1e-18));
  float gloss=1.-roughness;
  float direct=max(0.,dot(normal,u_semanticLight));
  float intensity=u_texelSun?u_texelSunIntensity:1.;
  float shine=dot(normal,view)>0.&&direct>0.?
    intensity*sheen*gloss*pow(max(0.,dot(normal,h)),4.+96.*gloss*gloss):0.;
  float diffuse=u_semanticAmbient+(u_texelSun?intensity:1.-u_semanticAmbient)*direct;
  if(u_scanMaterial&&!u_scanDaylight){diffuse=u_semanticAmbient;shine=0.;}
  vec3 lit=clamp(semanticLinear(pigment)*(diffuse+irradiance)+emission+shine+highlight,0.,1.);
  if(captured.a>0.){
    vec3 source=u_scanSourceView.xyz-world*u_scanSourceView.w;
    source*=inversesqrt(max(dot(source,source),1e-16));
    float weight=smoothstep(u_scanAngles.x,u_scanAngles.y,dot(view,source));
    lit=mix(lit,semanticLinear(captured.rgb),weight*captured.a*u_scanAppearance);
  }
  return semanticDisplay(lit);
}
`;function Zn(e,{updatesSince:t,geometryUpdatesSince:r,cutaway:a,samplingPlan:i,samplingGLSL:n,projectionPlan:s,spriteLOD:o,sharedShaders:l,print:f,pbrGLSL:c}={}){let d=sr(e);try{let w=function(ie,Pe,ue,ee,ve,Le,Ae,Ge,We,et,ot,Be,De,lt,gt,mt,dt,At,St,er,Kt){let Ur=ue&&!ee,Ea=ee||Kt,ua=et||ot,Aa=ua||De||gt||At,Yr=ee||Be||mt||St||Kt,Oa=[ie?.airPockets,ie?.layered,ie?.atlas,!!ie,!!Pe,!!ue,ee,!!ve?.media,!!ve?.lit,Le,Ae,Ge,We,et,ot,Be,De,lt,gt,mt,dt,At,St,er,Kt].join("/");if(_.has(Oa))return _.get(Oa);let zr=A(`#version 300 es
precision highp float;
layout(location=0) in vec3 a_point;
layout(location=1) in vec2 a_texel;
uniform mat4 u_view,u_proj;
uniform highp int u_historyFirst;
flat out highp int v_historyId;
out vec2 v_texel;
out vec3 v_world;
${Ur?"layout(location=2)in vec2 a_light;out vec2 v_light;":""}
${Aa?"layout(location=3)in vec3 a_rest;out vec3 v_rest;":""}
${ua?"layout(location=4)in vec2 a_marks;flat out vec2 v_marks;":""}
${De?"layout(location=5)in vec2 a_simUV;out vec2 v_simUV;":""}
${St?"layout(location=6)in vec3 a_shadingNormal;out vec3 v_shadingNormal;":""}
${er?"layout(location=7)in vec4 a_cornerTint;out vec4 v_cornerTint;":""}
out float v_depth;
out vec3 v_camera;
${Ae?"uniform vec2 u_surfaceViewport;uniform float u_vertexSnap;out vec2 v_affine;":""}
void main(){
  vec4 p=u_view*vec4(a_point,1.0);
  v_historyId=u_historyFirst>0 ? u_historyFirst+gl_VertexID/3 : 0;
  ${Ur?"v_light=a_light;":""}
  ${Aa?"v_rest=a_rest;":""}
  ${ua?"v_marks=a_marks;":""}
  ${De?"v_simUV=a_simUV;":""}
  ${St?"v_shadingNormal=a_shadingNormal;":""}
  ${er?"v_cornerTint=a_cornerTint;":""}
  v_texel=a_texel;v_world=a_point;v_depth=-p.z;v_camera=p.xyz;
  gl_Position=u_proj*p;
  ${Ae?`
  v_affine=a_texel*gl_Position.w;
  if(u_vertexSnap>0.0&&gl_Position.w>0.0){
    vec2 screen=(gl_Position.xy/gl_Position.w*.5+.5)*u_surfaceViewport;
    screen.y=u_surfaceViewport.y-screen.y;
    screen=floor(screen/u_vertexSnap+.5)*u_vertexSnap;
    screen.y=u_surfaceViewport.y-screen.y;
    gl_Position.xy=(screen/u_surfaceViewport*2.0-1.0)*gl_Position.w;
  }`:""}
}`,`#version 300 es
precision highp float;
precision highp int;
flat in highp int v_historyId;
uniform sampler2D u_atlas;
${Kt?xx:""}
${lt?"uniform highp sampler2D u_blockColor;uniform bool u_blockOn;uniform ivec2 u_blockOrigin;uniform vec3 u_blockTint;":""}
uniform vec4 u_range,u_splatPlane;
${ie?ka(ie.airPockets,ie.layered,ie.atlas):"uniform vec4 u_arrivalPlane;"}
uniform vec2 u_surfaceViewport;
uniform vec3 u_fog;
uniform bool u_index, u_graphDepth, u_portalCover;
uniform bool u_uvSlip, u_filterMatte, u_frontOnly;
uniform float u_filterSoftness;
${Ge?"uniform int u_geometryCode;uniform vec2 u_partGrid;"+o:""}
uniform vec4 u_uvTransform, u_uvBounds;
${Le?`uniform float u_samplingScale;
${n}`:""}
${Pe?a:""}
${ve?.media?Fr(ve.lit):""}
${ue?Ni:""}
${Ur?"uniform highp sampler2DArray u_surfaceLit;uniform int u_surfaceLightCount;in vec2 v_light;":""}
${Ea?"uniform highp sampler2D u_surfaceNormalMap;uniform bool u_hasSurfaceNormalMap;":""}
${Yr?"uniform bool u_surfaceNormals;uniform vec3 u_surfaceEye;":""}
${St?"in vec3 v_shadingNormal;":""}
${er?"in vec4 v_cornerTint;":""}
${Be?yx:""}
${mt?`uniform int u_surfacePbr;uniform bool u_pbrOrtho;uniform vec3 u_pbrBack;uniform float u_pbrArtScale;
`+(dt?`#define INK_PBR_FOOTPRINT
`:"")+(At?`#define INK_PBR_BANDS
`:"")+c:""}
${Aa?"in vec3 v_rest;":""}
${ua?"flat in vec2 v_marks;":""}
${De?D0:""}
${ot?`uniform float u_engravingArtScale;${mc(f)}`:""}
in vec2 v_texel;
in vec3 v_world;
in float v_depth;
in vec3 v_camera;
${Ae?"uniform bool u_affine;uniform vec4 u_projectionBounds;in vec2 v_affine;":""}
layout(location=0) out vec4 color;
layout(location=1) out vec4 depth;
${We&&!ie?"vec4 water;":"layout(location=2) out vec4 water;"}
${We?Li(ie):""}
${Yr?`
vec3 surfaceNormal(vec3 normal,vec3 dx,vec3 dy,vec2 du,vec2 dv,vec4 map,bool continuous){
  float det=du.x*dv.y-du.y*dv.x;
  if(map.a<.5||abs(det)<=1e-5*length(du)*length(dv))return normal;
  vec3 local=max(vec3(-127),(continuous?map.rgb*255.0:round(map.rgb*255.0))-128.0);
  if(dot(local,local)==0.0)return normal;
  vec3 tangent=normalize(dx*dv.y-dy*du.y)*sign(det);
  ${St?`tangent-=normal*dot(normal,tangent);
  if(dot(tangent,tangent)<1e-12)return normal;
  tangent=normalize(tangent);`:""}
  vec3 bitangent=cross(normal,tangent);
  // Positive map Y faces up the texture, opposite increasing row coordinates.
  bitangent*=dot(bitangent,(dx*dv.x-dy*du.x)*sign(det))<0.0?-1.0:1.0;
  return normalize(mat3(tangent,bitangent,normal)*local);
}
`:""}
${gt?`
mat3 texelFrame(vec3 dx,vec3 dy){
  vec3 right=normalize(dx),normal=normalize(cross(right,dy));
  return mat3(right,cross(normal,right),normal);
}
`:""}
void main(){
  if((u_frontOnly${Kt?"||u_tileFrontOnly":""})&&!gl_FrontFacing)discard;
  ${Ge?"if(!spriteGeometry(u_geometryCode,gl_FragCoord.xy*u_partGrid))discard;":""}
  vec2 uv=${Ae?"u_affine?v_affine*gl_FragCoord.w:v_texel":"v_texel"};
  vec2 rawTexel=u_uvSlip?uv*u_uvTransform.xy+u_uvTransform.zw:uv;
  vec2 texel=u_uvSlip?clamp(rawTexel,u_uvBounds.xy,u_uvBounds.zw):rawTexel;
  ${Ae?"if(u_affine&&!u_uvSlip)texel=clamp(texel,u_projectionBounds.xy,u_projectionBounds.zw);":""}
  ${Le?`
  if(u_paletteSampling)texel=clamp(texel,u_sampleRegion.xy,u_sampleRegion.xy+u_sampleRegion.zw-1.0);
  `:""}
  vec4 ink=texelFetch(u_atlas,ivec2(texel),0);
  ${Kt?`
  vec2 tileUV=rawTexel, stretch=u_tileWrap?u_tileWrapScale:vec2(1);
  if(u_tileWrap)tileUV=vec2(u_tileWrapRect.xy)+(rawTexel-vec2(u_tileWrapRect.xy)-.5)*stretch+u_tileWrapPhase;
  float tileSpan=max(length(dFdx(rawTexel)*stretch),length(dFdy(rawTexel)*stretch))*u_tileScale;
  ivec4 tileBounds=u_uvSlip?ivec4(u_uvBounds):u_tileBounds;
  vec4 tileInk=u_tileAlpha!=0||u_tileWrap ?
    tileSample(tileUV,u_tileAlpha!=0&&(tileSpan>1.?u_tileMinLinear:u_tileMagLinear),tileBounds):ink;
  if(u_tileWrap)texel=vec2(tileAddress(ivec2(floor(tileUV)),tileBounds))+.5;
  `:""}
  ${Le?`
  float q=gl_FragCoord.w;
  vec2 numerator=v_texel*q;
  vec2 scale=u_samplingScale*(u_uvSlip?u_uvTransform.xy:vec2(1.0));
  vec2 dx=(dFdx(numerator)-v_texel*dFdx(q))*scale/q;
  vec2 dy=(dFdy(numerator)-v_texel*dFdy(q))*scale/q;
  ${Ae?"if(u_affine){dx=dFdx(uv)*scale;dy=dFdy(uv)*scale;}":""}
  if(u_paletteSampling)ink=samplePalette(rawTexel,dx,dy,ink);
  `:""}
  ${lt?`
  if(u_blockOn){
    ivec2 coord=clamp(ivec2(texel)-u_blockOrigin,ivec2(0),textureSize(u_blockColor,0)-1);
    ink=vec4(round(texelFetch(u_blockColor,coord,0).rgb*u_blockTint)/255.0,1);
  }
  `:""}
  ${Be?`
  float semanticSpan=max(length(dFdx(rawTexel)),length(dFdy(rawTexel)))*u_semanticScale;
  vec4 detail,captured;
  vec3 emission;
  float metalness;
  if(u_semanticOn){
    vec2 coord=(rawTexel-u_semanticRect.xy-.5)/max(vec2(1),u_semanticRect.zw-1.);
    ${Kt?"if(u_tileWrap){coord=(texel-u_semanticRect.xy-.5)/max(vec2(1),u_semanticRect.zw-1.);semanticSpan=1.;}":""}
    semanticMaterial(coord,semanticSpan,ink,detail,emission,captured,metalness);
  }
  `:""}
  ${Yr?`
  // Use the surface UV frame even when affine sampling or snapping changes the lookup.
  vec3 dpdx=dFdx(v_world),dpdy=dFdy(v_world);
  vec3 geometricNormal=normalize(cross(dpdx,dpdy));
  vec3 normalSight=${Be?"u_semanticOn&&u_semanticOrtho?u_semanticBack:u_surfaceEye-v_world":"u_surfaceEye-v_world"};
  if(dot(geometricNormal,normalSight)<0.0)geometricNormal=-geometricNormal;
  vec2 scaleUV=u_uvSlip?u_uvTransform.xy:vec2(1);
  vec2 uvDx=dFdx(v_texel)*scaleUV,uvDy=dFdy(v_texel)*scaleUV;
  `:""}
  ${gt?"vec3 texelRestX=dFdx(v_rest),texelRestY=dFdy(v_rest);":""}
  ${De?"vec2 simUVx=dFdx(v_simUV),simUVy=dFdy(v_simUV);vec3 simRestX=dFdx(v_rest),simRestY=dFdy(v_rest);":""}
  ${ot?"vec3 restX=dFdx(v_rest),restY=dFdy(v_rest),worldX=dFdx(v_world),worldY=dFdy(v_world);vec2 texX=dFdx(v_texel),texY=dFdy(v_texel);":""}
  ${Kt?`if(u_tileAlpha!=0||u_tileWrap${Be?"&&!u_semanticOn":""})ink=tileInk;
  bool tileHide=u_tileAlpha==3?ink.a<tileThreshold(gl_FragCoord.xy):
    ink.a<(u_tileAlpha==2?u_tileCutoff:.5);`:"bool tileHide=ink.a<.5;"}
  if(tileHide||dot(u_arrivalPlane,vec4(v_world,1.0))<0.0||dot(u_splatPlane,vec4(v_camera,1.0))<0.0)discard;
  ${Pe?"float margin=sectionMargin(v_world,v_depth); if(margin<0.0)discard;":""}
  ${et?"color=vec4(v_world,v_marks.x);depth=vec4(v_rest,1);return;":""}
  if(u_filterMatte){color=vec4(vec3(u_filterSoftness),1);depth=vec4(0);water=vec4(0);return;}
  float d=clamp((v_depth-u_range.x)/(u_range.y-u_range.x),0.0,1.0);
  float fog=u_range.z<1.0?smoothstep(u_range.z,1.0,d)*u_range.w:0.0;
  ${er==="multiply"?"ink.rgb*=clamp(v_cornerTint.rgb,0.0,1.0);":er==="midpoint"?`
    vec3 tintShift=2.0*clamp(v_cornerTint.rgb,0.0,1.0)-1.0;
    ink.rgb+=tintShift*mix(1.0-ink.rgb,ink.rgb,lessThan(tintShift,vec3(0.0)));`:er?"ink.rgb=clamp(v_cornerTint.rgb+ink.rgb*(1.0-clamp(v_cornerTint.a,0.0,1.0)),0.0,1.0);":""}
  vec3 mark=vec3(0.0), rgb=ink.rgb;
  ${Kt?"bool receivesLight=u_tileAlpha==0||u_tileLit;":"const bool receivesLight=true;"}
  ${Ur?"vec3 irradiance=vec3(0);for(int i=0;i<32;i++){if(i>=u_surfaceLightCount)break;irradiance+=texelFetch(u_surfaceLit,ivec3(ivec2(v_light),i),0).rgb;}if(receivesLight)rgb=eSRGB(min(vec3(1),eLinear(rgb)*(vec3(1)+irradiance)));":""}
  ${Yr?`
  vec4 map=${Ea?"u_surfaceNormals&&u_hasSurfaceNormalMap?texelFetch(u_surfaceNormalMap,ivec2(texel),0):vec4(0)":"vec4(0)"};
  ${Be?"if(u_semanticOn)map=u_semanticNormals&&u_surfaceNormals?vec4(detail.rgb,1):vec4(0);":""}
  ${Kt?`if(u_tileWrap){
    vec2 period=floor((tileUV-vec2(u_tileWrapRect.xy))/vec2(u_tileWrapRect.zw));
    vec2 signFlip=mix(vec2(1),1.-2.*mod(period,2.),equal(u_tileWrapModes,ivec2(3)));
    map.xy=(128.+(map.xy*255.-128.)*signFlip)/255.;
  }`:""}
  vec3 base=geometricNormal;
  ${St?`if(dot(v_shadingNormal,v_shadingNormal)>1e-12){
    base=normalize(v_shadingNormal);
    if(dot(base,geometricNormal)<0.0)base=-base;
  }`:""}
  vec3 normal=surfaceNormal(base,dpdx,dpdy,uvDx,uvDy,map,${Be?"u_semanticOn":"false"});
  `:""}
  ${gt?`
  if(u_semanticOn&&u_texelMaterial&&u_surfaceNormals){
    vec3 local=detail.rgb*255.-128.;
    normal=normalize(texelFrame(dpdx,dpdy)*transpose(texelFrame(texelRestX,texelRestY))*local);
    if(!gl_FrontFacing)normal=-normal;
  }
  `:""}
  ${Be?"float sheen=u_semanticSpecular;":""}
  ${De?`
  if(u_semanticOn)simApply(v_simUV,v_rest,geometricNormal,simUVx,simUVy,simRestX,simRestY,dpdx,dpdy,rgb,detail.a,sheen,normal);
  `:""}
  ${mt&&De?"vec3 pbrPigment=u_semanticOn&&u_simCount>0?rgb:ink.rgb;":""}
  ${Be?"vec3 scanIrradiance=vec3(0),scanHighlight=vec3(0);":""}
  ${ee?`
  ${Be?"if(u_semanticOn&&(u_scanMaterial||u_texelMaterial))scanIrradiance=eSurfaceLighting(v_world,normal,false,vec3(0),geometricNormal,semanticObserver(v_world),detail.a,sheen,scanHighlight);else":""}
  if(receivesLight)rgb=eSRGB(min(vec3(1),eLinear(rgb)*(vec3(1)+eLighting(v_world,normal,false,vec3(0),geometricNormal))));
  `:""}
  ${Be?"if(u_semanticOn&&!u_index&&receivesLight)rgb=semanticFinish(rgb,normal,detail.a,sheen,emission,v_world,scanIrradiance,scanHighlight,captured);":""}
  ${mt?`
  if(u_surfacePbr!=0&&receivesLight){
    float det=uvDx.x*uvDy.y-uvDx.y*uvDy.x;
    vec3 tangent=(dpdx*uvDy.y-dpdy*uvDx.y)*sign(det);
    PbrTap taps[4];
    if(pbrSampleSpecular)for(int j=0;j<4;j++){
      vec2 offset=pbrTapOffset(gl_FragCoord.xy,u_pbrArtScale,j);
      vec3 at=v_world+dpdx*offset.x+dpdy*offset.y;
      float coverage=1.0;
      ${Pe?"if(sectionMargin(at,v_depth)<0.0)coverage=0.0;":""}
      taps[j]=PbrTap(at,normal,geometricNormal,u_pbrOrtho?u_pbrBack:u_surfaceEye-at,coverage);
    }
    rgb=pbrShade(u_surfacePbr,${De?"pbrPigment":"ink.rgb"},normal,geometricNormal,tangent,
      u_pbrOrtho?u_pbrBack:u_surfaceEye-v_world,v_world,${At?"v_rest":"v_world"},
      ${Be?"u_semanticOn?detail.a:.45,u_semanticOn?metalness:0.,0.,u_semanticOn?emission:vec3(0)":"0.45,0.0,0.0,vec3(0)"},taps);
  }`:""}
  ${Kt?`
  if(u_tileAlpha!=0&&!u_index){
    float diffuse=1.;
    if(u_tileLit${Be?"&&!u_semanticOn":""}${mt?"&&u_surfacePbr==0":""})
      diffuse=u_tileIntensity.x+u_tileIntensity.y*max(0.,dot(normal,u_tileLight));
    if(diffuse!=1.||u_tileGain!=0.)rgb=tileDisplay(tileLinear(rgb)*diffuse+tileLinear(ink.rgb)*u_tileGain);
  }`:""}
  ${ot?`
  if(v_marks.y>0.0){
    vec3 restN=cross(restX,restY),liveN=cross(worldX,worldY);
    if(length(restN)>1e-12&&length(liveN)>1e-12){
      restN=normalize(restN);
      float det=texX.x*texY.y-texX.y*texY.x;
      vec3 tangent=abs(det)>1e-9 ? (restX*texY.y-restY*texX.y)*sign(det) :
        cross(abs(restN.x)<.8?vec3(1,0,0):vec3(0,1,0),restN);
      rgb=surfaceEngraving(int(v_marks.y),rgb,v_rest,restN,normalize(tangent),normalize(liveN),
        max(length(restX),length(restY)),u_engravingArtScale,0.,vec3(0));
    }
  }`:""}
  ${ie?"if(!u_index)rgb=waterPaint(rgb,gl_FragCoord.xy,u_surfaceViewport,v_depth,mark);":""}
  ${ve?.media?"if(!u_index)rgb=envMedia(rgb,gl_FragCoord.xy,u_surfaceViewport,v_depth);":""}
  rgb=mix(rgb,u_fog,fog);
  ${Pe?"rgb=mix(rgb,u_sectionEdge.rgb,sectionInk(margin));":""}
  color=u_index?vec4(float(u_portalCover)):vec4(rgb,1.0);
  depth=vec4(d,0.0,0.0,1.0);water=vec4(mark,1.0);
  ${We?"splitOpaqueSurface(color,gl_FragCoord.z);":""}
  if(u_index&&v_historyId>0){
    depth=vec4(float(v_historyId&255),float((v_historyId>>8)&255),float(v_historyId>>16),255.)/255.;
  }
  if(u_index&&u_graphDepth){float z=round(d*16777215.0);water=vec4(mod(z,256.0),mod(floor(z/256.0),256.0),floor(z/65536.0),255.0)/255.0;}
}`);return _.set(Oa,zr),zr},pe=function(ie){e.activeTexture(e.TEXTURE0+Y);let Pe=K.get(ie);if(Pe)e.bindTexture(e.TEXTURE_2D,Pe);else{let ue=d.texture();e.compressedTexImage2D(e.TEXTURE_2D,0,ae.COMPRESSED_RGB_S3TC_DXT1_EXT,ie.width,ie.height,0,ie.blocks),K.set(ie,ue),W.blockBytes+=ie.blocks.byteLength,W.textureBytes+=ie.blocks.byteLength}},oe=function(ie,Pe){if(W.blockBytes=0,W.textureBytes=0,W.geometryBytes=0,O)throw new Error("Surface pipeline has been disposed");let ue=ie?.revision??0,ee=ie?.geometryRevision??0;if(h===ie&&L===ue&&P===ee&&E===ie.vertices&&F===Pe&&B===ie.normalPixels&&z===ie.cornerNormals&&M===ie.cornerTints&&j===ie.width&&U===ie.height)return;if(!ie||!(ie.vertices instanceof Float32Array)||ie.vertices.length%15||!Number.isSafeInteger(ie.width)||ie.width<1||!Number.isSafeInteger(ie.height)||ie.height<1||!(ie.pixels instanceof Uint8Array)||ie.pixels.length!==ie.width*ie.height*4||ie.normalPixels!==void 0&&(!(ie.normalPixels instanceof Uint8Array)||ie.normalPixels.length!==ie.pixels.length)||ie.cornerNormals!==void 0&&(!(ie.cornerNormals instanceof Float32Array)||ie.cornerNormals.length!==ie.vertices.length/5*3)||ie.cornerTints!==void 0&&(!(ie.cornerTints instanceof Float32Array)||ie.cornerTints.length!==ie.vertices.length/5*(ie.tintBlend?4:3))||!Number.isSafeInteger(ue)||ue<0||!Number.isSafeInteger(ee)||ee<0)throw new RangeError("Invalid sprite surface atlas");if(Math.max(ie.width,ie.height)>e.getParameter(e.MAX_TEXTURE_SIZE))throw new RangeError("Surface atlas exceeds GPU size limit");let ve=h!==ie||j!==ie.width||U!==ie.height;if(ve||E!==ie.vertices){if(!ie.vertices.every(Number.isFinite))throw new RangeError("Invalid sprite surface geometry");e.bindBuffer(e.ARRAY_BUFFER,T),e.bufferData(e.ARRAY_BUFFER,ie.vertices,ee?e.DYNAMIC_DRAW:e.STATIC_DRAW),W.geometryBytes=ie.vertices.byteLength}if(!ve&&E===ie.vertices&&P!==ee){let Be=r?.(ie,P),De=Be?.length?Math.min(...Be.map(mt=>mt.first)):0,lt=Be?.length?Math.max(...Be.map(mt=>mt.first+mt.count)):ie.vertices.length/5,gt=ie.vertices.subarray(De*5,lt*5);if(!gt.every(Number.isFinite))throw new RangeError("Invalid sprite surface geometry");e.bindBuffer(e.ARRAY_BUFFER,T),e.bufferSubData(e.ARRAY_BUFFER,De*20,gt),W.geometryBytes=gt.byteLength}if(ie.cornerNormals&&(ve||z!==ie.cornerNormals)){if(!ie.cornerNormals.every(Number.isFinite))throw new RangeError("Invalid surface corner normals");S??(S=d.allocate("Buffer")),e.bindBuffer(e.ARRAY_BUFFER,S),e.bufferData(e.ARRAY_BUFFER,ie.cornerNormals,ee?e.DYNAMIC_DRAW:e.STATIC_DRAW),W.geometryBytes+=ie.cornerNormals.byteLength}if(ie.cornerTints&&(ve||M!==ie.cornerTints)){if(!ie.cornerTints.every(Be=>Number.isFinite(Be)&&Be>=0&&Be<=1))throw new RangeError("Invalid surface corner tints");I??(I=d.allocate("Buffer")),e.bindBuffer(e.ARRAY_BUFFER,I),e.bufferData(e.ARRAY_BUFFER,ie.cornerTints,e.STATIC_DRAW),W.geometryBytes+=ie.cornerTints.byteLength}let Le=0,Ae=0,Ge=ie.width,We=ie.height;if(!ve&&L!==ue){let Be=t?.(ie,L);Be?.length&&(Le=Math.min(...Be.map(De=>De.x)),Ae=Math.min(...Be.map(De=>De.y)),Ge=Math.max(...Be.map(De=>De.x+De.width))-Le,We=Math.max(...Be.map(De=>De.y+De.height))-Ae)}function et(Be,De){if(De){e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,ie.width,ie.height,0,e.RGBA,e.UNSIGNED_BYTE,Be),W.textureBytes+=Be.byteLength;return}let lt=Ge*We*4;q.length<lt&&(q=new Uint8Array(lt));for(let gt=0;gt<We;gt++)q.set(Be.subarray(((Ae+gt)*ie.width+Le)*4,((Ae+gt)*ie.width+Le+Ge)*4),gt*Ge*4);e.texSubImage2D(e.TEXTURE_2D,0,Le,Ae,Ge,We,e.RGBA,e.UNSIGNED_BYTE,q.subarray(0,lt)),W.textureBytes+=lt}e.activeTexture(e.TEXTURE0+6),(ve||F!==Pe||L!==ue)&&(e.bindTexture(e.TEXTURE_2D,R),Pe?(e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,1,1,0,e.RGBA,e.UNSIGNED_BYTE,new Uint8Array(4)),W.textureBytes+=4):et(ie.pixels,ve||F!==Pe));let ot=B!==ie.normalPixels;ie.normalPixels&&(ve||ot||L!==ue)&&(e.activeTexture(e.TEXTURE0+24),D??(D=d.texture()),e.bindTexture(e.TEXTURE_2D,D),et(ie.normalPixels,ve||ot)),h=ie,E=ie.vertices,F=Pe,B=ie.normalPixels,z=ie.cornerNormals,M=ie.cornerTints,L=ue,P=ee,j=ie.width,U=ie.height},de=function(ie,Pe,ue,ee){let ve=(Pe?.key??"")+"|"+(ue?.key??"")+"|"+Number(ee),Le=ie.geometryRevision??0,Ae=ie.surfaceCharts??[],Ge=!ie.sceneMeshId||Ae.some(De=>!De.rest);if(Fe&&Re===ie&&Oe===ve&&(!Ge||Le===je))return;let We=ie.vertices.length/5,et=ee?7:5,ot=new Float32Array(We*et),Be=0;for(let De=0;De<We;De++){for(;Ae[Be]?.end<=De;)Be++;let lt=Ae[Be]?.first<=De?Ae[Be]:void 0,gt=(De-(lt?.first??0))*3,mt=De*et;if(ot.set(lt?.rest?.subarray(gt,gt+3)??ie.vertices.subarray(De*5,De*5+3),mt),ot[mt+3]=Pe?.select(lt?.objectId,lt?.materialId)??0,ot[mt+4]=ue?.mesh(lt)??0,ee&&lt){let{x:dt,y:At,width:St,height:er}=lt.region,Kt=(De-lt.first)*2;ot[mt+5]=lt.uv?.[Kt]??(ie.vertices[De*5+3]-dt-.5)/Math.max(1,St-1),ot[mt+6]=lt.uv?.[Kt+1]??(ie.vertices[De*5+4]-At-.5)/Math.max(1,er-1)}}Fe??(Fe=d.allocate("Buffer")),e.bindVertexArray(k),e.bindBuffer(e.ARRAY_BUFFER,Fe),e.bufferData(e.ARRAY_BUFFER,ot,Ge?e.DYNAMIC_DRAW:e.STATIC_DRAW),e.vertexAttribPointer(3,3,e.FLOAT,!1,et*4,0),e.vertexAttribPointer(4,2,e.FLOAT,!1,et*4,12),ee&&e.vertexAttribPointer(5,2,e.FLOAT,!1,et*4,20),Re=ie,Oe=ve,je=Le},Ue=function(ie,Pe,ue){let ee=Pe.frame.emitterSurfaceResolution??16;if(!Number.isSafeInteger(ee)||ee<4||ee>64)throw new RangeError("Surface light resolution must be 4..64");let ve=Math.min(64,Math.floor(e.getParameter(e.MAX_TEXTURE_SIZE)/ee));if(Z!==ie.vertices||H!==(ie.geometryRevision??0)||ge!==ee){ge=ee,Se=ie.vertices.length/15,Q=new Float32Array(Se*9);let De=new Float32Array(Se*6);for(let lt=0;lt<Se;lt++){let gt=lt%ve*ee,mt=Math.floor(lt/ve)*ee;for(let dt=0;dt<3;dt++)Q.set(ie.vertices.subarray(lt*15+dt*5,lt*15+dt*5+3),lt*9+dt*3),De.set([gt+.5+(dt===1?ee-1:0),mt+.5+(dt===2?ee-1:0)],lt*6+dt*2)}e.bindBuffer(e.ARRAY_BUFFER,ye),e.bufferData(e.ARRAY_BUFFER,Q,e.DYNAMIC_DRAW),e.bindBuffer(e.ARRAY_BUFFER,Te),e.bufferData(e.ARRAY_BUFFER,De,e.DYNAMIC_DRAW),Z=ie.vertices,H=ie.geometryRevision??0}let Le=Bu(ue),Ae=0;for(let De=0;De<Q.length;De+=9){let lt=Q.subarray(De,De+3),gt=[0,1,2].map(At=>Q[De+3+At]-lt[At]),mt=[0,1,2].map(At=>Q[De+6+At]-lt[At]),dt=[gt[1]*mt[2]-gt[2]*mt[1],gt[2]*mt[0]-gt[0]*mt[2],gt[0]*mt[1]-gt[1]*mt[0]];Ae=Math.imul(Ae,31)+(dt.reduce((At,St,er)=>At+St*(Le[er]-lt[er]),0)<0?1:0)|0}let Ge=[Z,H,Pe.shadow,Pe.cutoutRevision,ee],We=(De,lt)=>De?.length===lt.length&&lt.every((gt,mt)=>gt===De[mt]);if(We(X,Ge)&&We(re,Pe.rows)&&Ae===V){e.activeTexture(e.TEXTURE0+24),e.bindTexture(e.TEXTURE_2D_ARRAY,ne);return}let et=!We(X,Ge)||Ae!==V,ot=re;if(X=Ge,re=Pe.rows.slice(),V=Ae,!ne){ne=d.allocate("Texture"),e.activeTexture(e.TEXTURE0+24),e.bindTexture(e.TEXTURE_2D_ARRAY,ne);for(let De of[e.TEXTURE_MIN_FILTER,e.TEXTURE_MAG_FILTER])e.texParameteri(e.TEXTURE_2D_ARRAY,De,e.NEAREST);for(let De of[e.TEXTURE_WRAP_S,e.TEXTURE_WRAP_T])e.texParameteri(e.TEXTURE_2D_ARRAY,De,e.CLAMP_TO_EDGE)}G??(G=d.allocate("Framebuffer")),e.activeTexture(e.TEXTURE0+24),e.bindTexture(e.TEXTURE_2D_ARRAY,ne);let Be=[ve*ee,Math.max(1,Math.ceil(Se/ve))*ee];if(Be[1]>e.getParameter(e.MAX_TEXTURE_SIZE))throw new RangeError("Surface lighting charts exceed the GPU atlas budget");if(J[0]!==Be[0]||J[1]!==Be[1]||J[2]!==Pe.count){if(Be[0]*Be[1]*Pe.count>16777216)throw new RangeError("Surface lighting cache exceeds its texel budget");e.texImage3D(e.TEXTURE_2D_ARRAY,0,e.RGBA16F,...Be,Math.max(1,Pe.count),0,e.RGBA,e.FLOAT,null),J=[...Be,Pe.count],et=!0}if(e.bindFramebuffer(e.FRAMEBUFFER,G),e.framebufferTextureLayer(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,ne,0,0),e.drawBuffers([e.COLOR_ATTACHMENT0]),e.checkFramebufferStatus(e.FRAMEBUFFER)!==e.FRAMEBUFFER_COMPLETE)throw new Error("Surface lightmap target is incomplete");$??($=d.program(`#version 300 es
precision highp float;layout(location=0)in vec3 a_a;layout(location=1)in vec3 a_b;layout(location=2)in vec3 a_c;uniform vec2 u_lightSize;uniform float u_lightResolution;uniform int u_lightColumns;uniform vec3 u_surfaceEye;out vec3 v_world;flat out vec3 v_normal;void main(){vec2 q=vec2(gl_VertexID&1,gl_VertexID>>1);vec2 uv=(q*u_lightResolution-.5)/(u_lightResolution-1.0);v_world=a_a+(a_b-a_a)*uv.x+(a_c-a_a)*uv.y;v_normal=normalize(cross(a_b-a_a,a_c-a_a));if(dot(v_normal,u_surfaceEye-a_a)<0.0)v_normal=-v_normal;vec2 tile=vec2(gl_InstanceID%u_lightColumns,gl_InstanceID/u_lightColumns)*u_lightResolution;gl_Position=vec4((tile+q*u_lightResolution)/u_lightSize*2.0-1.0,0,1);}`,`#version 300 es
precision highp float;${Ni}
in vec3 v_world;flat in vec3 v_normal;out vec4 color;void main(){color=vec4(eLighting(v_world,v_normal,false,vec3(0)),1);}`)),e.disable(e.BLEND),e.disable(e.DEPTH_TEST),e.viewport(0,0,J[0],J[1]),e.useProgram($.p),$.set({...Pe.uniforms,u_lightSize:J.slice(0,2),u_lightColumns:ve,u_lightResolution:ee,u_surfaceEye:Le}),e.bindVertexArray(xe);for(let De=0;De<Pe.count;De++)!et&&We(ot?.subarray(De*44,De*44+44),Pe.rows.subarray(De*44,De*44+44))||(e.framebufferTextureLayer(e.FRAMEBUFFER,e.COLOR_ATTACHMENT0,ne,0,De),e.clearBufferfv(e.COLOR,0,[0,0,0,0]),$.set({u_ePick:De+1}),e.drawArraysInstanced(e.TRIANGLE_STRIP,0,4,Se))},_e=function(ie){let Pe=Ce.get(ie);if(!Pe){let Le=function(We,et){e.activeTexture(e.TEXTURE0+We);let ot=d.texture();return e.texImage2D(e.TEXTURE_2D,0,e.RGBA32UI,ee+1,ve+1,0,e.RGBA_INTEGER,e.UNSIGNED_INT,et),W.textureBytes+=et.byteLength,ot};var ue=Le;let{width:ee,height:ve}=ie.rect,Ae=Le(ke[0],ie.totals),Ge=ie.accents?Le(ke[1],ie.accents):Ae;Pe=[Ae,Ge],Ce.set(ie,Pe)}for(let ee=0;ee<ke.length;ee++)e.activeTexture(e.TEXTURE0+ke[ee]),e.bindTexture(e.TEXTURE_2D,Pe[ee])},Xe=function(ie){e.activeTexture(e.TEXTURE0+me);let Pe=Ne.get(ie);if(Pe){e.bindTexture(e.TEXTURE_2D_ARRAY,Pe);return}Pe=d.allocate("Texture"),Ne.set(ie,Pe),e.bindTexture(e.TEXTURE_2D_ARRAY,Pe),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MIN_FILTER,e.NEAREST_MIPMAP_NEAREST),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MAG_FILTER,e.NEAREST),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MAX_LEVEL,ie.levels.length-1);for(let[ue,{width:ee,height:ve,rgba:Le}]of ie.levels.entries())e.texImage3D(e.TEXTURE_2D_ARRAY,ue,e.RGBA8,ee,ve,ie.captured?4:3,0,e.RGBA,e.UNSIGNED_BYTE,Le),W.textureBytes+=Le.byteLength},ut=function(ie,{lighting:Pe,environment:ue,view:ee,projection:ve,range:Le,fog:Ae,index:Ge=!1,graphDepth:We=!1,glassLayers:et=!1,portalCover:ot=!1,arrivalPlane:Be=[0,0,0,0],clip:De=[0,0,0,0],water:lt,wet:gt,width:mt=1,height:dt=1,paletteSampling:At,surfaceNormals:St=!0,sceneryBlockTextures:er=!0,semanticMipmaps:Kt=!0,scanFrame:Ur,simulationLayers:Ea,eye:ua,back:Aa=[0,0,1],ortho:Yr,sun:Oa,tilesetLight:zr,samplingScale:Ra=1,geometryCode:oi=0,partGrid:eo=[1,1],section:si,anchors:nn,engraving:to,coverageFilter:Mr,historyFirst:hs=0,pbr:mr,pbrUniforms:ms,bindPbr:vs}){let Sa=ie?.blockTextures,Rn=Sa&&Sa.revision===ie.revision&&er&&!ie[B0]?.ranges.length&&(ae===void 0?ae=e.getExtension("WEBGL_compressed_texture_s3tc"):ae),Jr=Rn?Sa.ranges:void 0;if(te!==Sa||!Rn&&K.size){for(let $e of K.values())d.free($e);K.clear(),te=Sa}oe(ie,!!(Rn&&Sa.complete)),W.blockMode=Sa?Rn?"native-bc1":"decoded-rgba":void 0;let cr=ie.semanticMipmaps,ci=ie.tilesetMaterials,li=ie.tileWraps,fa=!!(ci||li),Sn=!!cr?.some($e=>$e.objectTexels),ro=!Ge&&!Mr&&cr?.find($e=>Ea?.get($e.simulation)?.active),wr=!!ro;if(tt.start(ie),Ve!==ie||Ke!==cr){for(let $e of Ne.values())d.free($e);Ne.clear(),Ve=ie,Ke=cr}if(At!==!1&&ie.paletteSampling!==void 0&&(!i||!n))throw new TypeError("Palette-filtered surfaces need SpriteSurface.samplingPlan and samplingGLSL");if(ie.projectionRanges!==void 0&&!s)throw new TypeError("Styled surface projection needs SpriteSurface.projectionPlan");let da=s?.(ie)??[],bs=At===!1?null:i?.(ie),ja=new Set((bs??[]).map($e=>$e.filter).filter(Boolean));for(let[$e,xt]of Ce)if(!ja.has($e)){for(let tr of new Set(xt))d.free(tr);Ce.delete($e)}let Na=ja.size>0,pa=!!(Pe?.active&&!Ge&&!Mr),ui=!!(ie.cornerNormals&&St&&!Ge&&!Mr),ao=ie.cornerTints&&!Ge&&!Mr&&!nn,Fn=ao?ie.tintBlend??"multiply":null,vr=pa&&!!(ui||ie.normalPixels||wr||Sn||cr?.some($e=>$e.chain.scan));if(vr||fa&&!pa)e.activeTexture(e.TEXTURE0+24),e.bindTexture(e.TEXTURE_2D,ie.normalPixels?D:R);else if(pa){let $e=e.getParameter(e.DRAW_FRAMEBUFFER_BINDING),xt=e.getParameter(e.VIEWPORT),tr=e.isEnabled(e.BLEND),Xt=e.isEnabled(e.DEPTH_TEST);Ue(ie,Pe,ee),e.bindFramebuffer(e.FRAMEBUFFER,$e),e.viewport(...xt),tr?e.enable(e.BLEND):e.disable(e.BLEND),Xt?e.enable(e.DEPTH_TEST):e.disable(e.DEPTH_TEST)}e.activeTexture(e.TEXTURE0+6),e.bindTexture(e.TEXTURE_2D,R);let qr=!Mr&&!Ge&&to&&ie.surfaceCharts?.some($e=>to.mesh($e))?to:null;(qr||nn||wr||Sn||mr?.hasBands)&&de(ie,nn,qr,wr),qr&&qr.bind();let Nt=w(gt,si,pa,vr,ue,Na,da.length>0,!!oi,et,!!nn,!!qr,!!cr,wr,!!Jr,Sn,!!mr,!!mr?.specularSampling,!!mr?.hasBands,ui,Fn,fa);mr&&vs(),e.useProgram(Nt.p),Nt.set({u_view:ee,u_proj:ve,u_range:Le,u_fog:Ae,u_atlas:6,...Jr&&{u_blockColor:Y},u_frontOnly:!!ie.frontOnly,...fa&&{u_tileScale:Ra,u_tileLight:zr.direction,u_tileIntensity:[zr.ambient,zr.intensity]},...Na&&{u_sampleTotals:ke[0],u_sampleAccents:ke[1],u_samplingScale:Ra},u_surfaceLightCount:Pe?.count??0,u_surfaceLit:24,...(vr||fa)&&{u_surfaceNormalMap:24,u_hasSurfaceNormalMap:!!ie.normalPixels},...(vr||cr||mr||ui||fa)&&{u_surfaceNormals:St,u_surfaceEye:ua??Bu(ee)},...mr&&{...ms,u_pbrOrtho:!!Yr,u_pbrBack:Aa,u_pbrArtScale:Ra},...cr&&{u_semanticAtlas:me,u_semanticLevels:Kt!==!1,u_semanticScale:Ra,u_semanticEye:ua??Bu(ee),u_semanticBack:Aa,u_semanticOrtho:!!Yr},...wr&&{u_simMasks:st},u_index:+Ge,u_historyFirst:hs,u_filterMatte:!!Mr,u_glassBoundary:13,u_graphDepth:We,u_portalCover:ot,u_arrivalPlane:Be,u_splatPlane:De,u_surfaceViewport:[mt,dt],u_geometryCode:oi,u_partGrid:eo,...qr&&{...qr.uniforms,u_engravingArtScale:Ra},...lt,...si,...ue?.uniforms,...Pe?.uniforms}),cr&&Xe(cr[0].chain);let zn;Jr&&(e.activeTexture(e.TEXTURE0+Y),zn=e.getParameter(e.TEXTURE_BINDING_2D),pe(Jr[0].texture));let fi;if(wr){e.activeTexture(e.TEXTURE0+st),fi=e.getParameter(e.TEXTURE_BINDING_2D);let $e=ro.simulation;tt.bind($e,Ea.get($e),St)}let di=()=>{Jr&&(e.activeTexture(e.TEXTURE0+Y),e.bindTexture(e.TEXTURE_2D,zn)),wr&&(e.activeTexture(e.TEXTURE0+st),e.bindTexture(e.TEXTURE_2D,fi))};if(e.bindVertexArray(k),ui?(e.bindBuffer(e.ARRAY_BUFFER,S),e.enableVertexAttribArray(6),e.vertexAttribPointer(6,3,e.FLOAT,!1,12,0)):e.disableVertexAttribArray(6),ao){e.bindBuffer(e.ARRAY_BUFFER,I),e.enableVertexAttribArray(7);let $e=ie.tintBlend?4:3;e.vertexAttribPointer(7,$e,e.FLOAT,!1,$e*4,0)}else e.disableVertexAttribArray(7);for(let[$e,xt]of[[3,qr||nn||wr||Sn||mr?.hasBands],[4,qr||nn],[5,wr]])xt?e.enableVertexAttribArray($e):e.disableVertexAttribArray($e);pa&&!vr?e.enableVertexAttribArray(2):e.disableVertexAttribArray(2);let pi=0;function no($e,xt){if(!da.length){e.drawArrays(e.TRIANGLES,$e,xt-$e);return}for(;$e<xt;){for(;da[pi]?.end<=$e;)pi++;let tr=da[pi],Xt=tr?.first<=$e?tr:null,lr=Math.min(xt,(Xt?Xt.end:tr?.first)??xt);Nt.set({u_affine:Xt?.affine??!1,u_vertexSnap:(Xt?.vertexSnap??0)*Ra,...Xt?.affine&&{u_projectionBounds:Xt.bounds}}),e.drawArrays(e.TRIANGLES,$e,lr-$e),$e=lr}}let hi=0,Mn=0,Pn=0,on=0,mi=0;function Cn($e,xt){if(!Mr&&!cr&&!Jr&&!mr&&!fa){no($e,xt);return}let tr=Mr||mr?ie.surfaceCharts??[]:[];for(;$e<xt;){for(;tr[hi]?.end<=$e;)hi++;for(;cr?.[Mn]?.end<=$e;)Mn++;let Xt=tr[hi],lr=Xt?.first<=$e?Xt:null,Tt=cr?.[Mn],Wr=Tt?.first<=$e?Tt:null;for(;Jr?.[Pn]?.end<=$e;)Pn++;let vi=Jr?.[Pn],Pr=vi?.first<=$e?vi:null;for(;ci?.[on]?.end<=$e;)on++;let Ga=ci?.[on],Fa=Ga?.first<=$e?Ga:null;for(;li?.[mi]?.end<=$e;)mi++;let Vr=li?.[mi],Ua=Vr?.first<=$e?Vr:null,bi=Math.min(xt,(Ua?Ua.end:Vr?.first)??xt,(Fa?Fa.end:Ga?.first)??xt,(lr?lr.end:Xt?.first)??xt,(Wr?Wr.end:Tt?.first)??xt,(Pr?Pr.end:vi?.first)??xt);if(Fa){let{x:Pt,y:Cr,width:kr,height:za}=Fa.region,Zr=Fa.settings;Nt.set({u_tileAlpha:["opaque","mask","blend"].indexOf(Zr.alphaMode)+1,u_tileFrontOnly:Zr.sidedness==="front",u_tileLit:Zr.lighting==="lit",u_tileCutoff:Zr.alphaCutoff,u_tileGain:Zr.emissiveGain,u_tileMinLinear:Zr.minFilter==="linear",u_tileMagLinear:Zr.magFilter==="linear",u_tileBounds:[Pt,Cr,Pt+kr-1,Cr+za-1]})}else fa&&Nt.set({u_tileAlpha:0,u_tileFrontOnly:!1});if(Ua){let{start:Pt,size:Cr,modes:kr,scale:za,phase:Zr}=Ua.mapping;Nt.set({u_tileWrap:!0,u_tileWrapRect:[...Pt,...Cr],u_tileWrapModes:kr,u_tileWrapScale:za,u_tileWrapPhase:Zr})}else fa&&Nt.set({u_tileWrap:!1});if(Pr?(pe(Pr.texture),Nt.set({u_blockOn:!0,u_blockOrigin:[Pr.region.x,Pr.region.y],u_blockTint:Pr.tint})):Jr&&Nt.set({u_blockOn:!1}),Mr&&Nt.set({u_filterSoftness:Mr.at(lr?.materialId)}),mr&&Nt.set({u_surfacePbr:mr.surface(lr)*(mr.shadows?.receivesSurface(lr)===!1?-1:1)}),Wr){let{chain:Pt,region:Cr}=Wr,kr=(Wr.objectTexels||Wr.liveLight)&&Oa;Xe(Pt),Nt.set({u_semanticOn:!0,u_semanticRect:[Cr.x,Cr.y,Cr.width,Cr.height],u_semanticMax:Pt.levels.length-1,u_semanticStrength:Pt.emissionStrength,u_semanticLight:kr?.direction??Pt.rule.light,u_semanticSpecular:Pt.rule.specular,u_semanticAmbient:kr?.ambient??Pt.rule.ambient,u_semanticNormals:Pt.normal,u_texelMaterial:!!Wr.objectTexels,u_texelSun:!!kr,u_texelSunIntensity:kr?.intensity??1,u_scanMaterial:!!Pt.scan,u_scanCaptured:Pt.captured,u_scanDaylight:Ur?.daylight??!0,u_scanAppearance:Ur?.appearance??0,...Pt.captured&&{u_scanSourceView:Pt.scan.sourceView,u_scanAngles:Pt.scan.angles}})}else cr&&Nt.set({u_semanticOn:!1});if(wr){let Pt=Wr?.simulation,Cr=Ea.get(Pt);Nt.set(Cr?.active?tt.bind(Pt,Cr,St):{u_simCount:0})}no($e,bi),$e=bi}}if(Na){let $e=ke.map(xt=>(e.activeTexture(e.TEXTURE0+xt),e.getParameter(e.TEXTURE_BINDING_2D)));try{let xt=ja.values().next().value;_e(xt);for(let{first:tr,end:Xt,shift:lr,filter:Tt}of bs)Tt&&Tt!==xt&&(_e(Tt),xt=Tt),Nt.set({u_uvSlip:!!lr,...lr&&{u_uvTransform:lr.transform,u_uvBounds:lr.bounds},u_paletteSampling:!!Tt,...Tt&&{u_sampleRegion:[Tt.rect.x,Tt.rect.y,Tt.rect.width,Tt.rect.height],u_sampleRule:[Tt.rule.alphaCoverage,Tt.rule.protectCoverage,Tt.rule.tieTolerance],u_sampleCount:Tt.colors.length,...Tt.swatches.length&&{u_sampleSwatches:Tt.swatches},u_protectCount:Tt.rule.protect.length,...Tt.highlights.length&&{u_sampleProtected:Tt.highlights}}}),Cn(tr,Xt)}finally{for(let xt=0;xt<ke.length;xt++)e.activeTexture(e.TEXTURE0+ke[xt]),e.bindTexture(e.TEXTURE_2D,$e[xt]);di(),e.activeTexture(e.TEXTURE0)}return}let Dn=ie[B0],sn=Dn?.vertices===ie.vertices&&Dn.width===ie.width&&Dn.height===ie.height?Dn.ranges:[],cn=0;for(let{first:$e,end:xt,transform:tr,bounds:Xt}of sn)$e>cn&&(Nt.set({u_uvSlip:!1}),Cn(cn,$e)),Nt.set({u_uvSlip:!0,u_uvTransform:tr,u_uvBounds:Xt}),Cn($e,xt),cn=xt;let ln=h.vertices.length/5;cn<ln&&(Nt.set({u_uvSlip:!1}),Cn(cn,ln)),di(),e.activeTexture(e.TEXTURE0)};var u=w,m=pe,g=oe,p=de,v=Ue,x=_e,b=Xe,y=ut;let _=l?.cache??new Map,A=l?.program??d.program,k=d.allocate("VertexArray"),T=d.allocate("Buffer"),R=d.texture();e.bindVertexArray(k),e.bindBuffer(e.ARRAY_BUFFER,T),e.enableVertexAttribArray(0),e.vertexAttribPointer(0,3,e.FLOAT,!1,20,0),e.enableVertexAttribArray(1),e.vertexAttribPointer(1,2,e.FLOAT,!1,20,12),e.bindVertexArray(null);let h,E,F,B,z,M,S,I,D,L=-1,P=-1,j=0,U=0,O=!1,q=new Uint8Array(0),W={textureBytes:0,geometryBytes:0,blockBytes:0},Y=7,K=new Map,ae,te,$,ne,G,J=[],X,re,V,Z,H,Q,Se,ge,xe=d.allocate("VertexArray"),ye=d.allocate("Buffer"),Te=d.allocate("Buffer");e.bindVertexArray(k),e.bindBuffer(e.ARRAY_BUFFER,Te),e.enableVertexAttribArray(2),e.vertexAttribPointer(2,2,e.FLOAT,!1,8,0),e.bindVertexArray(xe),e.bindBuffer(e.ARRAY_BUFFER,ye);for(let ie=0;ie<3;ie++)e.enableVertexAttribArray(ie),e.vertexAttribPointer(ie,3,e.FLOAT,!1,36,ie*12),e.vertexAttribDivisor(ie,1);e.bindVertexArray(null);let Fe,Re,Oe,je,Ce=new Map,ke=[1,2],me=5,Ne=new Map,st=11,tt=I0(e,d,st),Ve,Ke;return{draw:ut,get stats(){return{...W}},dispose(){O||(O=!0,d.dispose())}}}catch(_){throw d.dispose(),_}}var _x=`#version 300 es
precision highp float;
layout(location=0) in vec3 a_position;
uniform mat4 u_view,u_projection;
out vec3 v_world,v_camera;
void main(){
  v_world=a_position;
  vec4 camera=u_view*vec4(a_position,1.0);
  v_camera=camera.xyz;
  gl_Position=u_projection*camera;
}`;function wx(e){return`#version 300 es
precision highp float;
in vec3 v_world,v_camera;
uniform mat4 u_projection;
uniform vec4 u_arrivalPlane,u_clip;
uniform float u_tolerance;
${e??""}
void main(){
  if(dot(u_arrivalPlane,vec4(v_world,1.0))<0.0||dot(u_clip,vec4(v_camera,1.0))<0.0)discard;
  ${e?"if(sectionMargin(v_world,-v_camera.z)<0.0)discard;":""}
  vec4 p=u_projection*vec4(0.0,0.0,v_camera.z-u_tolerance,1.0);
  gl_FragDepth=clamp(p.z/p.w*0.5+0.5,0.0,1.0);
}`}function L0(e,t,r){let a=sr(e);try{let p=function(x,b){let y=d[b];y?e.bindVertexArray(y.vao):(y=d[b]={vao:a.allocate("VertexArray"),positions:a.allocate("Buffer"),indices:a.allocate("Buffer")},e.bindVertexArray(y.vao),e.bindBuffer(e.ARRAY_BUFFER,y.positions),e.vertexAttribPointer(0,3,e.FLOAT,!1,0,0),e.enableVertexAttribArray(0),e.bindBuffer(e.ELEMENT_ARRAY_BUFFER,y.indices)),y.points!==x.positions&&(e.bindBuffer(e.ARRAY_BUFFER,y.positions),y.points?.length===x.positions.length?e.bufferSubData(e.ARRAY_BUFFER,0,x.positions):e.bufferData(e.ARRAY_BUFFER,x.positions,e.DYNAMIC_DRAW),y.points=x.positions),y.faces!==x.indices&&(e.bufferData(e.ELEMENT_ARRAY_BUFFER,x.indices,e.STATIC_DRAW),y.faces=x.indices),e.drawElements(e.TRIANGLES,x.indices.length,e.UNSIGNED_INT,0)},v=function(x,b,y){let{depthProxy:_,view:A,projection:w,arrivalPlane:k,clip:T,section:R}=x;if(g?.plan===_&&g.clip===T&&b===u&&y===m)return l;if(e.bindFramebuffer(e.FRAMEBUFFER,f),u!==b||m!==y){e.activeTexture(e.TEXTURE0+t);let F=s();if(e.bindTexture(e.TEXTURE_2D,l),e.texImage2D(e.TEXTURE_2D,0,e.DEPTH_COMPONENT24,b,y,0,e.DEPTH_COMPONENT,e.UNSIGNED_INT,null),e.bindTexture(e.TEXTURE_2D,F),e.framebufferTexture2D(e.FRAMEBUFFER,e.DEPTH_ATTACHMENT,e.TEXTURE_2D,l,0),e.drawBuffers([e.NONE]),e.readBuffer(e.NONE),e.checkFramebufferStatus(e.FRAMEBUFFER)!==e.FRAMEBUFFER_COMPLETE)throw new Error("Splat depth proxy framebuffer is incomplete");u=b,m=y}let h=!!R;c.has(h)||c.set(h,a.program(_x,wx(h?r:null)));let E=c.get(h);e.viewport(0,0,b,y),e.disable(e.BLEND),e.enable(e.DEPTH_TEST),e.depthFunc(e.LESS),e.depthMask(!0),e.clearBufferfv(e.DEPTH,0,[1]),e.useProgram(E.p),E.set({u_view:A,u_projection:w,u_arrivalPlane:k,u_clip:T,u_tolerance:_.tolerance,...R});for(let[F,B]of _.meshes.entries())p(B,F);return e.bindVertexArray(null),e.disable(e.DEPTH_TEST),g={plan:_,clip:T},l};var i=p,n=v;e.activeTexture(e.TEXTURE0+t);let s=()=>e.getParameter(e.TEXTURE_BINDING_2D),o=s(),l=a.texture(),f=a.allocate("Framebuffer");e.bindTexture(e.TEXTURE_2D,o);let c=new Map,d=[],u=0,m=0,g;return{prepare:v,dispose:a.dispose}}catch(s){throw a.dispose(),s}}var kx=32*1024*1024,O0=29;function j0(e,t,r){let a=sr(e),i=new Map,n=new Map,s=0,o=a.allocate("VertexArray");function l(c){let d=i.get(c);if(d){i.delete(c),i.set(c,d),e.bindTexture(e.TEXTURE_2D_ARRAY,d);return}for(;s+c.values.byteLength>kx&&i.size;){let[m,g]=i.entries().next().value;a.free(g),s-=m.values.byteLength,i.delete(m)}d=a.allocate("Texture"),e.bindTexture(e.TEXTURE_2D_ARRAY,d),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MIN_FILTER,e.NEAREST),e.texParameteri(e.TEXTURE_2D_ARRAY,e.TEXTURE_MAG_FILTER,e.NEAREST);let u=c.values.length/(c.width*c.height*4);e.texImage3D(e.TEXTURE_2D_ARRAY,0,e.RGBA32F,c.width,c.height,u,0,e.RGBA,e.FLOAT,c.values),i.set(c,d),s+=c.values.byteLength}function f(c,d,u,m){let g=[!!c,c?.airPockets,c?.layered,c?.atlas,!!d,!!u?.media,!!u?.lit,m].join("/");if(n.has(g))return n.get(g);let p=a.program(`#version 300 es
precision highp float;
uniform mat4 u_view,u_proj;
uniform vec3 u_anchor,u_right,u_up;
uniform vec2 u_size,u_pivot;
uniform float u_units;
out vec2 v_texel;
out vec3 v_world;
void main(){
  vec2 corner=vec2(gl_VertexID & 1,gl_VertexID >> 1)*u_size;
  v_texel=corner;
  v_world=u_anchor+u_units*((corner.x-u_pivot.x)*u_right+(u_pivot.y-corner.y)*u_up);
  gl_Position=u_proj*u_view*vec4(v_world,1.0);
}`,`#version 300 es
precision highp float; precision highp int;
uniform highp sampler2DArray u_sprite;
uniform mat4 u_view,u_proj;
uniform mat3 u_normalAxes;
uniform vec3 u_eye,u_plane,u_back,u_fog,u_sun;
uniform vec4 u_range,u_splatPlane;
uniform vec2 u_surfaceViewport,u_artScale,u_sunGain,u_size;
uniform int u_phase,u_step;
uniform bool u_ortho,u_depth,u_normal,u_emission,u_baked,u_effect,u_index,u_graphDepth,u_portalCover,u_markPass,u_historyOwner;
uniform float u_scale,u_effectDepth,u_filterSoftness;
uniform bool u_filterMatte;
${c?ka(c.airPockets,c.layered,c.atlas):"uniform vec4 u_arrivalPlane;"}
${d?r:""}
${u?.media?Fr(u.lit):""}
${t.glsl}
in vec2 v_texel;
in vec3 v_world;
layout(location=0) out vec4 color;
layout(location=1) out vec4 depth;
${m&&!c?"vec4 water;":"layout(location=2) out vec4 water;"}
${m?Li(c):""}
void main(){
  vec2 pixel=gl_FragCoord.xy*u_artScale;
  if(spriteRank(pixel,u_phase)<u_step)discard;
  ivec2 size=textureSize(u_sprite,0).xy;
  vec2 texel=all(equal(vec2(size),u_size))?v_texel:v_texel/u_size*vec2(size);
  ivec2 tx=clamp(ivec2(texel),ivec2(0),size-1);
  vec4 ink=texelFetch(u_sprite,ivec3(tx,u_effect?3:0),0);
  if(ink.a*64.0<=float(spriteRank(pixel+vec2(3,5),u_phase^45)))discard;
  vec4 material=texelFetch(u_sprite,ivec3(tx,1),0);
  vec3 ray=u_ortho?-u_back:normalize(v_world-u_eye);
  float facing=-dot(ray,u_plane);
  if(facing<=1.0e-7)discard;
  vec3 position=v_world+ray*(u_depth?(u_effect?u_effectDepth:material.w)*u_scale/facing:0.0);
  vec4 camera=u_view*vec4(position,1.0);
  if(dot(u_arrivalPlane,vec4(position,1.0))<0.0||dot(u_splatPlane,camera)<0.0)discard;
  vec4 projected=u_proj*camera;
  float z=0.5+0.5*projected.z/projected.w;
  if(z<0.0||z>1.0||projected.w<=0.0)discard;
  gl_FragDepth=z;
  if(u_markPass){color=vec4(0);depth=vec4(0);return;}
  float axial=-camera.z;
  ${d?"float margin=sectionMargin(position,axial);if(margin<0.0)discard;":""}
  float d=clamp((axial-u_range.x)/(u_range.y-u_range.x),0.0,1.0);
  float fog=u_range.z<1.0?smoothstep(u_range.z,1.0,d)*u_range.w:0.0;
  vec3 glow=u_emission&&!u_effect?texelFetch(u_sprite,ivec3(tx,2),0).rgb:vec3(0);
  float gain=u_normal&&!u_effect&&dot(material.xyz,material.xyz)>1.0e-8?
    u_sunGain.x+u_sunGain.y*max(0.0,dot(normalize(u_normalAxes*material.xyz),u_sun)):1.0;
  vec3 rgb=u_baked?(gain==1.0?ink.rgb:max(vec3(0),ink.rgb-glow)*gain+glow):ink.rgb*gain+glow;
  rgb=clamp(rgb,0.0,1.0);
  vec3 mark=vec3(0);
  ${c?"if(!u_index)rgb=waterPaint(rgb,gl_FragCoord.xy,u_surfaceViewport,axial,mark);":""}
  ${u?.media?"if(!u_index)rgb=envMedia(rgb,gl_FragCoord.xy,u_surfaceViewport,axial);":""}
  rgb=mix(rgb,u_fog,fog);
  ${d?"rgb=mix(rgb,u_sectionEdge.rgb,sectionInk(margin));":""}
  color=u_filterMatte?vec4(vec3(u_filterSoftness),1):u_index?vec4(float(u_portalCover)):vec4(rgb,1);
  depth=u_historyOwner?vec4(0):vec4(d,0,0,1);
  water=vec4(mark,1);
  ${m?"splitOpaqueSurface(color,z);":""}
  if(u_index&&u_graphDepth){
    float packedDepth=round(d*16777215.0);
    water=vec4(mod(packedDepth,256.0),mod(floor(packedDepth/256.0),256.0),floor(packedDepth/65536.0),255.0)/255.0;
  }
}`);return n.set(g,p),p}return{draw(c,d){let{view:u,projection:m,eye:g,back:p,ortho:v,sun:x,artScale:b,range:y,fog:_,width:A,height:w,wet:k,water:T,environment:R,section:h,index:E,graphDepth:F,anchors:B,coverageFilter:z,historyOwner:M,glassLayers:S,portalCover:I,arrivalPlane:D,clip:L}=d,P=f(k,h,R,S);e.useProgram(P.p),e.bindVertexArray(o),e.activeTexture(e.TEXTURE0+O0),P.set({u_sprite:O0,u_view:u,u_proj:m,u_eye:g,u_back:p,u_ortho:v,u_sun:x?.direction??[0,1,0],u_sunGain:x?[x.ambient,x.intensity]:[1,0],u_artScale:b,u_range:y,u_fog:_,u_surfaceViewport:[A,w],u_index:!!E,u_markPass:!!B,u_historyOwner:!!M,u_filterMatte:!!z,u_glassBoundary:13,u_graphDepth:!!F,u_portalCover:!!I,u_arrivalPlane:D,u_splatPlane:L,...T,...h,...R?.uniforms});for(let j of c){let{placement:U,at:O,axes:q,normalAxes:W,phase:Y,step:K,cutoutLevel:ae,reprojection:te}=j,pe=te?.view??j.view,oe=!te&&U.atlas.cutoutImage?.(pe,ae),$=te?.image??(oe||t.tile(j));l($),P.set({u_anchor:O,u_right:q.right,u_up:q.up,u_plane:q.normal,u_size:[pe.rect.width,pe.rect.height],u_pivot:[pe.pivot.x,pe.pivot.y],u_units:pe.unitsPerPixel*U.scale,u_scale:U.scale,u_phase:Y,u_filterSoftness:z?.at(U.material)??1,u_step:K,u_depth:U.depth,u_normal:!!x&&U.lighting,u_emission:U.emission,u_baked:U.atlas.emissionMode==="baked",u_normalAxes:[...W.right,...W.up,...W.normal],u_effect:!1,u_effectDepth:0}),e.drawArrays(e.TRIANGLE_STRIP,0,4);let ne=oe?U.atlas.effect(pe)?.depth:$.effectDepth;ne!==void 0&&(oe&&l(t.tile(j)),P.set({u_effect:!0,u_effectDepth:ne}),e.drawArrays(e.TRIANGLE_STRIP,0,4))}e.activeTexture(e.TEXTURE0)},dispose:()=>a.dispose()}}var Tx=`
float contributionAlpha(float power, float density, bool solid) {
  if (power > 0.0 || power < -4.5) return 0.0;
  float g = density * exp(power);
  return solid ? 0.99 * smoothstep(0.38, 0.62, g) : min(0.99, g);
}`,N0=e=>e?.glsl??Tx,xc=`
uniform highp sampler2D u_constraintSlots, u_constraintRows;
uniform int u_constraintDefault, u_constraintMap, u_constraintLab, u_constraintPairs;
int contributionSlot(int index) {
  int span = textureSize(u_constraintSlots, 0).x * 4;
  int slot = int(texelFetch(u_constraintSlots, ivec2((index % span) / 4, index / span), 0)[index & 3]);
  return slot > 0 ? slot : u_constraintDefault;
}
`,yc=`
uniform int u_constraintMask;
vec4 maskSettings(int slot) { return texelFetch(u_constraintRows, ivec2(u_constraintMask, slot - 1), 0); }
`,Lu=e=>`
flat LOOK_IO vec4 v_maskCenter;
flat LOOK_IO vec3 v_maskNormal;
flat LOOK_IO vec3 v_maskAxis;
${e?"flat LOOK_IO vec4 v_maskSecond;":""}
`,G0=e=>`
uniform vec2 u_lookViewport;
uniform mat4 u_lookProjection;
uniform float u_lookOrtho, u_lookRadius;
${e?"uniform highp sampler2D u_maskTextures; uniform float u_maskTime;":""}
float maskAt(int slot) {
  vec4 settings = maskSettings(slot);
  if (settings.x == 0.0) return 1.0;
  vec2 screen = (gl_FragCoord.xy * 2.0 / u_lookViewport - 1.0) /
    vec2(u_lookProjection[0][0], u_lookProjection[1][1]);
  vec3 center = v_maskCenter.xyz;
  vec3 ray = vec3(u_lookOrtho > 0.5 ? vec2(0.0) : screen, -1.0);
  vec3 at = vec3(screen * (u_lookOrtho > 0.5 ? 1.0 : -center.z), center.z);
  float facing = dot(v_maskNormal, ray);
  vec3 offset = vec3(0.0);
  if (abs(facing) > 1e-7) {
    float advance = dot(v_maskNormal, center - at) / facing;
    if (abs(advance) <= u_lookRadius && -center.z + advance > 0.0)
      offset = at + advance * ray - center;
  }
  vec4 limits = texelFetch(u_constraintRows, ivec2(u_constraintMask + 2, slot - 1), 0);
  float scalar = v_maskCenter.w + dot(v_maskAxis, offset);
  ${e?`if (settings.x == 2.0) {
    vec2 uv = vec2(scalar,v_maskSecond.w + dot(v_maskSecond.xyz,offset));
    if (limits.w == 0.0 && (any(lessThan(uv,vec2(0))) || any(greaterThanEqual(uv,vec2(1))))) scalar=0.0;
    else {
      vec4 dim=texelFetch(u_constraintRows,ivec2(u_constraintMask+4,slot-1),0);
      bool repeat=texelFetch(u_constraintRows,ivec2(u_constraintMask+5,slot-1),0).x > 0.0;
      int frame=int(max(0.0,floor(u_maskTime*dim.w)));
      frame=repeat ? frame%int(dim.z) : min(frame,int(dim.z)-1);
      ivec2 pixel=ivec2(floor(fract(uv)*dim.xy));
      int at=int(limits.z)+(frame*int(dim.y)+pixel.y)*int(dim.x)+pixel.x;
      int width=textureSize(u_maskTextures,0).x;
      scalar=texelFetch(u_maskTextures,ivec2(at%width,at/width),0).r;
    }
  }`:""}
  float f = clamp((scalar - limits.x) * limits.y, 0.0, 1.0);
  if (settings.z == 1.0) f = f * f * (3.0 - 2.0 * f);
  if (settings.z == 2.0) f = step(1.0, f);
  return settings.w > 0.0 ? 1.0 - f : f;
}
`,U0=e=>`
uniform highp sampler2D u_lookSites;
void placeMask(int index, int slot, vec3 posed, vec3 viewCenter, mat3 worldToRest, mat3 view) {
  v_maskCenter = vec4(viewCenter, 0.0);
  v_maskNormal = vec3(0.0);
  v_maskAxis = vec3(0.0);
  ${e?"v_maskSecond = vec4(0.0);":""}
  if (slot == 0) return;
  vec4 settings = maskSettings(slot);
  if (settings.x == 0.0) return;
  ivec2 uv = ivec2((index & 511) * 2, index >> 9);
  vec3 normal = texelFetch(u_lookSites, uv, 0).xyz;
  vec3 rest = texelFetch(u_lookSites, uv + ivec2(1,0), 0).xyz;
  vec4 axis = texelFetch(u_constraintRows, ivec2(u_constraintMask + 1, slot - 1), 0);
  v_maskNormal = view * transpose(worldToRest) * normal;
  v_maskAxis = view * (settings.y > 0.0 ? transpose(worldToRest) * axis.xyz : axis.xyz);
  vec3 point=settings.y > 0.0 ? rest : posed;
  v_maskCenter.w = dot(point, axis.xyz) + axis.w;
  ${e?`if (settings.x == 2.0) {
    vec4 second=texelFetch(u_constraintRows,ivec2(u_constraintMask+3,slot-1),0);
    v_maskSecond=vec4(view*(settings.y > 0.0 ? transpose(worldToRest)*second.xyz : second.xyz),dot(point,second.xyz)+second.w);
  }`:""}
}
`,q0=`
    float m = floor(maskAt(v_policySlot) * 65535.0 + 0.5);
    od = vec4(mod(m,256.0), floor(m/256.0), 0.0, 255.0) / 255.0;
`;var _r=64,W0=`
vec3 axialPosition(vec2 pixel, float axial, vec2 size) {
  vec2 screen = (pixel * 2.0 / size - 1.0) / vec2(u_proj[0][0], u_proj[1][1]);
  return vec3(screen * (u_ortho > 0.5 ? 1.0 : axial), -axial);
}`,V0=`
float pixelStyleThreshold(int mode, ivec2 p) {
  const float ordered[16] = float[16](0.0,8.0,2.0,10.0,12.0,4.0,14.0,6.0,3.0,11.0,1.0,9.0,15.0,7.0,13.0,5.0);
  if (mode == 1) return (ordered[(p.x & 3) + ((p.y & 3) << 2)] + 0.5) / 16.0;
  if (mode == 2) return ((p.x + p.y) & 1) != 0 ? 0.75 : 0.25;
  return (float((p.x + p.y) & 3) + 0.5) / 4.0;
}
`,Ou=`
uniform highp sampler2D u_relight;
vec4 relightAt(int row) { return texelFetch(u_relight, ivec2(row & 511, row >> 9), 0); }
`;function qi(e,t,{water:r=!1,airPockets:a=!1,layered:i=!1,atlas:n=!1,portal:s=!1,instances:o=!1,contributions:l=!1,masked:f=!1,textured:c=!1,layeredGlass:d=!1,coverageRules:u,materialStyles:m=!1,environment:g=!1,emitterFog:p=!1,relighting:v=!1,optical:x=!1,stableDetail:b,cutaway:y,airflow:_,footprints:A=!1,footprintGLSL:w,engraving:k=!1,marks:T=!1,screenPrintGLSL:R,spriteReconstruction:h,facingColors:E=!1,gaussianDegree:F,splatPaint:B=!1,gaussianProxy:z=!1,coverageVote:M=!1,coverageFilter:S=!1,gaussianMaterials:I=!1,surfaceOrder:D=!1,depthMeshProxy:L=!1,gaussianFilter:P=!1,pbr:j,sharedContours:U=!1}={}){if(A&&typeof w!="string")throw new Error("Footprint shaders need SplatFootprints.glsl");let O=u?.coverageStride??4,q=u?.continuousCoverage??1,W=u?.softCoverage??2,Y=u?.nonSurface??2559,K=u?.continuousVariance??.25,ae=u?.continuousLow??.16,te=u?.continuousHigh??.3,pe=A?`if(u_idx>3.5){
    if(!footprintPlane||v_coverage==${W}||v_color.a<1.0||g<0.5${x?"||hasOptical":""})discard;
    o=vec4(0.0);od=vec4(0.0);oa=vec4(0.0);return;
  }`:"",oe=`
  if (stat) { for (int i = 0; i < 4; i++) { vec4 h4 = u_hitf[i]; if (h4.w > 0.0 && distance(pos, h4.xyz) < h4.w) color = vec3(1.0, 0.97, 0.88); } }
  else { float ai = float(a_index); for (int i = 0; i < 8; i++) { vec3 f3 = u_fl[i]; if (f3.z > 0.0 && ai >= f3.x && ai < f3.y) color = vec3(1.0, 0.97, 0.88); } }`,$=`
  v_as = (flags & 128) != 0 ? 1.0 : 0.0; v_ast = v_as > 0.5 ? float(((kraw >> 12) & 1) | (((kraw >> 14) & 1) << 1)) : 0.0;
  for (int i = 0; i < 4; i++) { if (i >= u_azn) break; vec4 z4 = u_az[i]; float zm = clamp(0.5 + (z4.w - distance(pos, z4.xyz)) / (2.0 * u_asoft), 0.0, 1.0); if (zm > v_as) { v_as = zm; v_ast = u_azst; } }`,ne=`#version 300 es
precision highp float; precision highp int;
uniform highp sampler2D u_data;
${E?E.splatVertexGLSL:""}
${F!==void 0?fc(F):""}
${I?zh:""}
${D?Wh:""}
${z?uh:""}
${h?"uniform highp sampler2D u_spriteLod; uniform int u_spriteLodCount; flat out int v_spriteLod;":""}
uniform mat4 u_view, u_proj;
uniform bool u_geometryDepth;
uniform vec2 u_viewport;
uniform float u_focal, u_time, u_scale, u_snap, u_dilate, u_near, u_ortho, u_idx;
uniform bool u_motionCadence, u_motionWind;
uniform vec4 u_effectTimes, u_effectWind;
uniform vec2 u_waterAndRainTime, u_rainWind; uniform float u_emissiveWind;
${_?.glsl??""}
uniform float u_paintMarker; uniform int u_afterimageStart; flat out int v_paint;
${B?"uniform highp sampler2D u_splatPaintRows; uniform bool u_splatPaintPass; uniform int u_splatPaintCount;":""}
uniform int u_splatCoverage; uniform float u_materialGridScale; flat out int v_coverage;
${b?`uniform vec2 u_detailTexture, u_detailGeometry;
flat out float v_detailGeometry, v_detailTexture;
${b.glsl}`:""}
${v?Ou+"flat out vec4 v_relight;":""}
${d?"uniform float u_glassTolerance; flat out float v_glassNearDepth;":""}
${x?`uniform highp sampler2D u_optical;
flat out vec4 v_optical;
flat out vec3 v_scatterTint, v_reflectTint;
flat out float v_opticalFog;`:""}
uniform vec4 u_actor; uniform float u_reveal, u_fade; uniform vec3 u_camdir; uniform ivec2 u_dyn;
uniform vec4 u_rev, u_rbox;   // the lit part of the world: centre x, z, sin and cos of the view's turn; then near, far, near half-width, far half-width
uniform vec4 u_sh[16]; uniform int u_shn;
uniform vec4 u_wc[4]; uniform vec4 u_wd[4];   // where a blow is about to land: painted on the ground itself (a disc that fills, or a lane), so grass cannot hide it
uniform vec4 u_hitf[4]; uniform vec3 u_fl[8];   // places just struck (a ball each), and bodies just hurt (a run of splats each): both go white for an instant
uniform highp sampler2D u_eco; uniform highp sampler2D u_bones; uniform float u_ecoOn;   // what the ground remembers, a texel to each unit of it: burnt, burning, frozen, and how high the ground is there   // round shadows: x, z, ground height, radius
uniform vec2 u_season;   // how far autumn, and how far winter, has come
${t?`uniform float u_sampleWithdrawal;
`+t.glsl:""}
uniform vec4 u_born;   // growth you can watch: when the diorama was shown, how fast its clock runs, how long a dab takes to grow, and the loop (0: once)
uniform vec2 u_cut;       // how wide a view is cleared between you and the eye, and how low it reaches
uniform float u_wl, u_slice; uniform vec2 u_lid; uniform vec4 u_pit; uniform vec4 u_portal; uniform vec2 u_pdoor; uniform vec3 u_eye;   // a doorway standing square to z (centre x, sill y, z, and which side of it this place is on), its half-width and height, and where the eye is
uniform vec3 u_fog;
uniform vec4 u_arrivalPlane;
uniform vec4 u_fogp;   // haze start, haze max, depth range near, depth range far
layout(location=0) in vec2 a_corner;
layout(location=1) in int a_index;
${o?"layout(location=2) in int a_instance; uniform highp sampler2D u_instances;":""}
${A?"uniform highp sampler2D u_footprintRows,u_footprintParams; flat out vec4 v_footprintMap; flat out vec2 v_footprintStyle, v_footprintZ; flat out vec4 v_footprintPlane;":""}
out vec2 v_d; out vec3 v_conic; out vec4 v_color; out float v_depth;
${j?"uniform highp sampler2D u_pbrRows;uniform int u_pbrRowCount;flat out vec4 v_pbrRow,v_pbrPigment;flat out vec3 v_pbrCenter;flat out int v_pbrIndex;":""}
${P?`uniform vec4 u_gaussianFilter;
flat out vec4 v_gaussianX,v_gaussianY,v_gaussianZ;
flat out float v_gaussianGain;
${qo.glsl}`:""}
${s?"flat out vec3 v_portalDepth;":""}
${!s||d||L?"flat out float v_ownerDepth;":""}
${y?"flat out vec4 v_sectionSample;":""}
out float v_gl; out float v_as; out float v_ast; uniform vec4 u_az[4]; uniform int u_azn; uniform float u_asoft, u_azst;
${r&&!s?"flat out float v_waterAxial;":""}
${g?"flat out float v_envAxial;":""}
${e?e.vsDecl:""}// Inked detail (an option, off unless asked for): a dab may carry a 4 by 4 picture of the surface under it. Its two half-axes are
// carried to the screen here and turned inside out, so each pixel can find where on the surface it is looking.
uniform highp sampler2D u_fine; uniform float u_fineOn;
// Carried lights (the game's lantern, things on fire): where each is and how far it reaches, how strong, the palette, and for each palette
// colour the next lighter one of its own family. What is near a light steps up its own colours; nothing is tinted.
uniform vec4 u_lamp[8]; uniform float u_lamps[8]; uniform int u_lampN; uniform float u_lampGain; uniform vec3 u_lpal[${_r}]; uniform int u_lup[${_r}];
flat out vec4 v_fm; flat out vec4 v_ft; flat out float v_fk; flat out float v_lit; flat out float v_ix;
${l||f?`${xc}flat out int v_policySlot;`:""}
${f?yc+Lu(c).replaceAll("LOOK_IO","out")+U0(c):""}
${m?"uniform highp sampler2D u_materialStyles; uniform bool u_materialPatterned, u_materialStylesOn; flat out vec4 v_pixelStyle; flat out float v_pixelFog;":""}
${k?x0:""}
${T?Qh:""}
uniform bool u_preserveSceneY;
${U?`
uniform int u_contourStage;
layout(location=2) in vec4 a_highBounds;
layout(location=3) in vec4 a_highConic;
layout(location=4) in vec4 a_nativeBounds;
layout(location=5) in vec4 a_nativeConic;
layout(location=6) in vec4 a_contourColor;
layout(location=7) in vec4 a_contourDepth;
layout(location=8) in vec4 a_contourStyle;
out vec4 highBounds, highConic, nativeBounds, nativeConic, contourColor, contourDepth, contourStyle;

void projectGrid(vec2 ndc, vec3 screenCov, bool continuous, bool snap, vec2 viewport,
    float gridScale, out vec4 bounds, out vec4 conic) {
  bounds = conic = vec4(0.0);
  float variance = continuous ? ${K} * gridScale * gridScale : u_dilate;
  float A = screenCov.x + variance, B = screenCov.y, C = screenCov.z + variance;
  float det = A * C - B * B;
  if (det <= 0.0) return;
  vec2 ext = min(3.0 * sqrt(vec2(A, C)), vec2(2048.0));
  if (snap) { vec2 px = floor((ndc * 0.5 + 0.5) * viewport) + 0.5; ndc = px / viewport * 2.0 - 1.0; }
  if (any(greaterThan(abs(ndc) - ext * 2.0 / viewport, vec2(1.0)))) return;
  bounds = vec4(ndc, ext);
  conic = vec4(vec3(C, -B, A) / det, 1.0);
}
`:""}
void main(){
  ${U?`
  if (u_contourStage >= 2) {
    vec4 bounds = u_contourStage == 2 ? a_highBounds : a_nativeBounds;
    vec4 conic = u_contourStage == 2 ? a_highConic : a_nativeConic;
    if (conic.w == 0.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    v_conic = conic.xyz;
    v_d = a_corner * bounds.zw;
    v_color = a_contourColor;
    v_depth = a_contourDepth.x;
    v_lit = a_contourDepth.y;
    v_gl = a_contourDepth.z;
    v_paint = int(a_contourDepth.w);
    v_ix = a_contourStyle.x;
    v_coverage = int(a_contourStyle.y);
    v_as = a_contourStyle.z;
    v_ast = a_contourStyle.w;
    v_ownerDepth = 0.0;
    v_fm = v_ft = vec4(0.0);
    v_fk = -1.0;
    ${b?"v_detailGeometry = v_detailTexture = 1.0;":""}
    gl_Position = vec4(bounds.xy + a_corner * (bounds.zw * 2.0 / u_viewport), 0.0, 1.0);
    return;
  }
  highConic = nativeConic = vec4(0.0);
  `:""}
  int record = a_index;
  ${o?`ivec2 inst = ivec2((a_instance & 15) * 16, a_instance >> 4);
  vec4 meta;
  if (a_instance != 0) {
    meta = texelFetch(u_instances, inst + ivec2(3, 0), 0);
    record += int(meta.x);
  }`:""}
  int row = record >> 9, col = (record & 511) << 2; v_ix = float(a_index);
  ${h?`v_spriteLod=a_index<u_spriteLodCount
    ? int(texelFetch(u_spriteLod,ivec2((a_index&511)>>2,a_index>>9),0)[a_index&3]) : 0;`:""}
  ${z?`
  int proxyIndex=a_index;
  v_gaussianProxy=proxyIndex<u_gaussianProxyCount
    ? int(texelFetch(u_gaussianProxyRows,ivec2((proxyIndex>>2)&511,proxyIndex>>11),0)[proxyIndex&3]) : 0;
  if (v_gaussianProxy<0) { gl_Position=vec4(2,2,2,1); return; }
  `:""}
  vec4 t0 = texelFetch(u_data, ivec2(col, row), 0);
  vec4 t1 = texelFetch(u_data, ivec2(col + 1, row), 0);
  vec4 t2 = texelFetch(u_data, ivec2(col + 2, row), 0);
  vec4 t3 = ${o?"a_instance != 0 ? vec4(0.0) : ":""}texelFetch(u_data, ivec2(col + 3, row), 0);
  v_paint = (u_paintMarker != 0.0 && t3.z == u_paintMarker ||
    u_afterimageStart > 0 && a_index >= u_afterimageStart) ? 1 : 0;
  ${B?`if (u_splatPaintPass) {
    int index = a_index;
    v_paint = index < u_splatPaintCount ?
      int(texelFetch(u_splatPaintRows, ivec2((index >> 2) & 511, index >> 11), 0)[index & 3]) : 0;
  }`:""}
  ${m?"v_pixelStyle = texelFetch(u_materialStyles, ivec2(record & 511, row), 0);":""}
  ${A?`
  vec4 brush0=texelFetch(u_footprintRows,ivec2((record & 511)*2,row),0);
  vec4 brush1=texelFetch(u_footprintRows,ivec2((record & 511)*2+1,row),0);
  float footprintId=brush0.x;
  bool surfaceBrush=brush1.w>0.5;
  vec2 brushU=vec2(0.0),brushV=vec2(0.0);
  bool hasFootprint=footprintId>0.0;
  vec4 footprintMap=hasFootprint?texelFetch(u_footprintParams,ivec2(int(footprintId)-1,0),0):vec4(0.0);
  vec4 footprintSettings=hasFootprint?texelFetch(u_footprintParams,ivec2(int(footprintId)-1,1),0):vec4(0.0);
  v_footprintStyle=vec2(footprintId,footprintSettings.x);
  `:""}
  vec3 pos = t0.xyz; float alpha = t0.w;
  if (alpha <= 0.0 || (!u_preserveSceneY && pos.y < -30.0)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }   // (what is put away is put far below: it is not drawn from there)
  mat3 cov = mat3(t1.x, t1.y, t1.z,  t1.y, t2.x, t2.y,  t1.z, t2.y, t2.z);
  ${o?`if (a_instance != 0) {
    int options = int(meta.w);
    if ((options & 2) != 0) {
      vec4 cut = texelFetch(u_instances, inst + ivec2(4, 0), 0);
      vec3 delta = pos - cut.xyz;
      if (dot(delta, delta) <= cut.w) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    }
    if ((options & 1) != 0) {
      vec4 axis = texelFetch(u_instances, inst + ivec2(13, 0), 0);
      pos = pos * axis.w + axis.xyz;
      cov *= axis.w * axis.w;
    } else {
      vec4 a = texelFetch(u_instances, inst, 0);
      vec4 b = texelFetch(u_instances, inst + ivec2(1, 0), 0);
      vec4 c = texelFetch(u_instances, inst + ivec2(2, 0), 0);
      mat3 transform = transpose(mat3(a.xyz, b.xyz, c.xyz));
      pos = transform * pos + vec3(a.w, b.w, c.w);
      cov = transform * cov * transpose(transform);
    }
    if (pos.y < -30.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    alpha *= meta.z;
    ${m?"float originalShade = t1.w; vec2 originalRamp = v_pixelStyle.zw;":""}
    if (meta.y > 0.0) for (int i = 0; i < 16; i++) {
      if (i >= int(meta.y)) break;
      vec4 pair = texelFetch(u_instances, inst + ivec2(5 + i / 2, 0), 0);
      vec2 swap = i % 2 == 0 ? pair.xy : pair.zw;
      ${m?`
      if (originalShade == swap.x) t1.w = swap.y;
      if (originalRamp.x == swap.x) v_pixelStyle.z = swap.y;
      if (originalRamp.y == swap.x) v_pixelStyle.w = swap.y;`:"if (t1.w == swap.x) { t1.w = swap.y; break; }"}
    }
  }`:""}
  vec3 color = vec3(mod(t1.w, 256.0), mod(floor(t1.w / 256.0), 256.0), floor(t1.w / 65536.0)) / 255.0;
  ${j?`
  v_pbrIndex=a_index;
  v_pbrRow=a_index>=0&&a_index<u_pbrRowCount?texelFetch(u_pbrRows,ivec2(a_index&511,a_index>>9),0):vec4(0);
  v_pbrPigment=vec4(color,0);
  if(v_pbrRow.z>0.0){
    int albedo=int(v_pbrRow.z)-1;
    v_pbrPigment.rgb=vec3(albedo>>16,(albedo>>8)&255,albedo&255)/255.0;
  }
  `:""}
  vec3 color0 = color; mat3 FM = mat3(1.0); v_fk = -1.0; v_lit = 0.0; v_fm = vec4(0.0); v_ft = vec4(0.0);
  int kraw = int(t2.w), flags = kraw / 16, kind = kraw - flags * 16;
  ${t?"if (!sampleCoverageVisible(kraw, u_sampleWithdrawal)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }":""}
  float ph = t3.x, sp = t3.y, rg = t3.z, ex = t3.w, sc = u_scale;
  bool snap = false, stat = a_index < u_dyn.x || a_index >= u_dyn.y, pv = (flags & 8) != 0, green = (flags & 2) == 0 && color.g - max(color.r, color.b) > 0.06, veg = green || (flags & 6) == 0 && color.b - color.g > 0.15 && color.r - color.g > 0.08, fire = false;   // what grows: green things, and the purple grass
  if (u_ecoOn > 0.5 && stat && !pv && abs(t0.x) < 80.0 && t0.z > -208.0 && t0.z < 80.0) {
    vec4 eco = texelFetch(u_eco, ivec2(clamp(floor(t0.xz) + vec2(80.0, 208.0), vec2(0.0), vec2(159.0, 287.0))), 0);
    float hb = fract(sin(dot(floor(t0.xyz / 0.4), vec3(27.1, 61.7, 13.3))) * 4375.85), up = t0.y - (eco.a * 25.5 - 8.0);
    if ((flags & 4) != 0) { if (eco.b > hb * 0.8 + 0.1) { float h2 = fract(hb * 17.3), lm = dot(color, vec3(0.3, 0.59, 0.11)); kind = 0;   // water under frost: ice, still, with pale cracks in it
        color = h2 < 0.1 ? vec3(0.54, 0.52, 0.58) : lm < 0.34 || h2 < 0.7 ? vec3(0.56, 0.77, 0.96) : vec3(0.96, 0.95, 0.92); } }
    else if (eco.g > 0.9 && veg) { float fl = fract(hb * 7.0 + u_time * (2.0 + hb * 3.0)); fire = true; flags = flags | 2;   // alight
      color = fl < 0.33 ? vec3(1.0, 0.82, 0.29) : fl < 0.7 ? vec3(0.94, 0.54, 0.14) : vec3(0.72, 0.31, 0.10); }
    else if (eco.r > hb * 0.9 + 0.05 && (flags & 2) == 0) {   // burnt: leaves are gone, grass is black stubble, and everything else there is sooted
      if (veg) { if (up > 1.1) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; } veg = false; green = false; sc *= 0.72;
        color = eco.g > 0.1 && fract(hb * 13.0 + u_time * 0.7) < 0.12 ? vec3(0.94, 0.54, 0.14) : hb < 0.5 ? vec3(0.07, 0.06, 0.07) : vec3(0.17, 0.13, 0.12); }
      else color *= 0.5; }
    else if (veg && eco.b > hb * 0.8 + 0.1 && up < 1.2) { float lm = dot(color, vec3(0.3, 0.59, 0.11)); veg = false; green = false; color = lm < 0.45 ? vec3(0.54, 0.52, 0.58) : lm < 0.62 ? vec3(0.56, 0.77, 0.96) : vec3(0.96, 0.95, 0.92); }   // rime on the grass
  }
  bool fabric = (kraw & 6144) == 4096;
  float foliageTime = u_motionCadence ? u_effectTimes.x : u_time;
  float bendTime = fabric && u_motionCadence ? u_effectTimes.y : foliageTime;
  float fallTime = u_motionCadence ? ((kraw & 8192) != 0 ? u_waterAndRainTime.y : u_effectTimes.z) : u_time;
  float flickerTime = u_motionCadence ? u_effectTimes.w : u_time;
  float waterTime = u_motionCadence ? u_waterAndRainTime.x : u_time;
  if (kind == 1) { alpha *= 0.62 + 0.38 * sin(flickerTime * sp + ph); snap = u_snap > 0.5; }                      // twinkle
  else if (kind == 2) { float pr = fract(fallTime * sp / rg + ph); pos.y -= pr * rg; alpha *= 1.0 - pr * pr; sc *= 1.0 + pr * ex;
    pos.xz += u_rainWind * (pr * rg / max(sp, 0.00001)); }   // fall
  else if (kind == 3) { float pr = fract(u_time * sp / rg + ph); pos.y += pr * rg; pos.x += sin(pr * 7.0 + ph * 50.0) * 0.25 * pr;
                        alpha *= (1.0 - pr) * smoothstep(0.0, 0.1, pr); sc *= 0.6 + pr * ex; }                 // rise
  else if (kind == 4) { color += vec3(0.3) * smoothstep(0.75, 1.0, sin(waterTime * sp + ph)); }                   // shimmer
  else if (kind == 5) { float a = u_time * sp, c = cos(a), s = sin(a);
                        mat3 R = mat3(c, 0.0, -s,  0.0, 1.0, 0.0,  s, 0.0, c); pos = R * pos; cov = R * cov * transpose(R); FM = R; } // orbit
  else if (kind == 6) { pos.y += sin(u_time * sp + ph) * rg; }                                                 // bob
  else if (kind == 7) { alpha *= 0.82 + 0.18 * sin(flickerTime * sp + ph); }                                        // glow
  else if (kind == 8) { float f = 0.2 + 0.8 * abs(sin(u_time * sp + ph)); pos.x = rg + (pos.x - rg) * f; pos.z = ex + (pos.z - ex) * f; pos.y += 0.14 * sin(u_time * sp * 0.31 + ph); }   // flap about a pivot
  else if (kind == 9) { pos.xz *= 1.0 + rg * sin(u_time * sp + ph - pos.y * ex); }                                                         // swell about the centre line
  else if (kind == 10) { float q = length(pos.xz), w = min(1.0, q * 0.22); pos.y += rg * w * sin(u_time * sp + ph - q * ex);
                         pos.xz += rg * 0.6 * w * vec2(-pos.z, pos.x) / max(q, 0.01) * sin(u_time * sp * 0.7 + ph - q * ex * 0.6); }                 // writhe outward from the centre
  else if (kind == 11) {
    ${_?"if (u_motionWind && (kraw & 8192) != 0) pos.xz += (fabric ? u_effectWind.zw : u_effectWind.xy) * airflowBend(bendTime, ph, sp, rg); else":""}
    { pos.x += rg * sin(bendTime * sp + pos.y * 1.3 + pos.z * 0.9 + ph); pos.y += rg * 0.6 * sin(bendTime * sp * 1.3 + pos.x * 1.1 + ph); }
    vec2 dv = pos.xz - u_actor.xy; float q = length(dv); if (u_actor.z > 0.0 && q < u_actor.z && pos.y - u_actor.w < 2.3 && pos.y - u_actor.w > -0.4) { float pf = 1.0 - q / u_actor.z; pos.xz += dv / max(q, 0.05) * pf * pf * 0.5; pos.y -= pf * pf * 0.07; } }
  else if (kind == 12 || kind == 13) { int bi = int(ph + 0.5) * 3; ivec2 bq = ivec2(bi % 768, bi / 768); vec4 b0 = texelFetch(u_bones, bq, 0), b1 = texelFetch(u_bones, bq + ivec2(1, 0), 0), b2 = texelFetch(u_bones, bq + ivec2(2, 0), 0);   // carried by a bone: the splat is kept as it was made, and turned and moved here
                         mat3 A = mat3(b0.x, b1.x, b2.x, b0.y, b1.y, b2.y, b0.z, b1.z, b2.z); vec3 p1 = A * pos + vec3(b0.w, b1.w, b2.w); cov = A * cov * transpose(A); FM = A;
                         if (rg > 0.0) { int ci = int(sp + 0.5) * 3; ivec2 cq = ivec2(ci % 768, ci / 768); vec4 c0 = texelFetch(u_bones, cq, 0), c1 = texelFetch(u_bones, cq + ivec2(1, 0), 0), c2 = texelFetch(u_bones, cq + ivec2(2, 0), 0);   // shared with a second bone: its place is blended
                           p1 = mix(p1, vec3(dot(c0.xyz, pos) + c0.w, dot(c1.xyz, pos) + c1.w, dot(c2.xyz, pos) + c2.w), rg); }
                         pos = p1;
                         if (kind == 13) { pos.x += 0.022 * sin(foliageTime * 1.9 + pos.y * 1.3 + pos.z * 0.9 + 1.0); pos.y += 0.0132 * sin(foliageTime * 2.47 + pos.x * 1.1 + 1.0); } }   /* carried, and then stirred by the wind as hair and grass are */
  else if (kind == 15) { float pr = fract(foliageTime * sp / rg + ph); pos.y -= pr * rg; pos.x += sin(pr * 11.0 + ph * 40.0) * ex; pos.z += cos(pr * 7.0 + ph * 23.0) * ex * 0.6;   // flutter down: a leaf or a flake, swinging as it falls
                         alpha *= smoothstep(0.0, 0.05, pr) * (1.0 - smoothstep(0.92, 1.0, pr)); }
  else if (kind == 14) { float hg = max(0.0, pos.y - ex); pos.x += rg * hg * sin(foliageTime * sp + ph); pos.z += rg * 0.6 * hg * sin(foliageTime * sp * 0.73 + ph * 1.7); }   // sways as a whole from its foot (a placed copy: ex is where its foot is)
  if ((flags & 2) != 0 && (kind == 1 || (kind == 7 && ex != -7.0))) alpha *= 1.0 - u_emissiveWind;
  if ((flags & 32) != 0) { float gt = (u_time - u_born.x) * u_born.y; if (u_born.w > 0.0) gt = mod(gt, u_born.w); float gs = clamp((gt - ex) / u_born.z, 0.0, 1.0);   // born: not there till its time, then it grows to its size
                           if (gs <= 0.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; } sc *= gs * (2.0 - gs); }
  else if ((flags & 64) != 0) { float wt = clamp(((u_time - u_born.x) * u_born.y - ex) / 2.0, 0.0, 1.0); color = mix(color, color * vec3(0.58, 0.62, 0.7), wt); }   // wet: from its time on it darkens, as rain soaks it
  // The portal is not a picture. A piece of the other place really stands beyond the ring; of it, only what the eye sees through the
  // ring is drawn, and of this place, whatever lies beyond the ring on that same line of sight is left out.
  if (u_portal.w != 0.0) { bool thr = false; float sg = u_portal.w;
    if ((pos.z - u_portal.z) * sg < -0.12 && (u_eye.z - u_portal.z) * sg > 0.05) { vec3 hp = u_eye + (pos - u_eye) * ((u_eye.z - u_portal.z) / (u_eye.z - pos.z)); thr = abs(hp.x - u_portal.x) < u_pdoor.x && hp.y > u_portal.y && hp.y < u_portal.y + u_pdoor.y; }
    if (pv ? !thr : (thr && stat)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; } }
  else if (pv) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
  ${s?"":"if (dot(u_arrivalPlane, vec4(pos, 1.0)) < 0.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }"}
  // under a roof, the storey over your head is not drawn at all: the cut comes down from above to just over head height, block by block
  if (u_lid.y > 0.0 && !pv) { float hl = fract(sin(dot(floor(pos.xyz / 0.5), vec3(12.9898, 78.233, 37.719))) * 43758.5453); if (pos.y > u_lid.x + (stat ? 0.0 : 0.9) + (1.0 - u_lid.y) * (7.0 + 3.0 * hl)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; } }
  // what moves (an enemy, a barrel, a saw, a rail's lights) is held to the same lit circle as the ground it stands on: nothing shows out in the black where there is no floor
  if (u_reveal > 0.0 && !stat && !pv && u_rbox.x > 0.5) { float hv2 = fract(sin(dot(floor(pos.xyz / 0.5), vec3(12.9898, 78.233, 37.719))) * 43758.5453); if (clamp((u_rbox.x - distance(pos.xz, u_rev.xy)) / 2.2, 0.0, 1.0) <= hv2 * 0.86 + 0.04) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; } }
  if (u_reveal > 0.0 && stat) {
    // The world exists only around you. Scenery stays exactly where it stands and comes up out of black, patch by patch:
    // when its cell arrives, and again at the edge of the lit ground, which trails a little behind as you run.
    // It forms in solid half-unit blocks, not as loose specks: every splat in a block appears at the same moment, low blocks before
    // high ones, so a tree arrives trunk first and its crown in clumps.
    float hv = fract(sin(dot(floor(t0.xyz / 0.5), vec3(12.9898, 78.233, 37.719))) * 43758.5453), hs = fract(float(a_index) * 0.6180339), yr = clamp(t0.y - u_actor.w, 0.0, 9.0);
    float de = pv ? 9.0 : u_rbox.x - distance(pos.xz, u_rev.xy) - (1.0 - u_fade) * 50.0;   // how far inside the circle of world round you this is
    bool own = kind == 2 || kind == 3 || kind == 8 || kind == 9 || kind == 10 || kind == 14 || kind == 15;   // these use the last number for their own motion, so they carry no arrival time
    float te = min(clamp((de - yr * 0.1) / 2.2, 0.0, 1.0), own ? 1.0 : clamp((u_time - ex) / 0.7 - yr * 0.06, 0.0, 1.0));
    if (te <= hv * 0.86 + 0.04) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }   // not formed yet: nothing is drawn, so what shows is plain black
    // seasons: everything green turns, a patch at a time: to amber and rust in autumn, to snow in winter
    if (green && !fire && u_season.x + u_season.y > 0.0) {
      float lm = dot(color, vec3(0.3, 0.59, 0.11)), hp = fract(sin(dot(floor(pos.xz / 0.7), vec2(41.3, 17.7))) * 9731.1) * 0.999;
      if (hp < u_season.y) color = lm < 0.3 ? vec3(0.34, 0.31, 0.42) : lm < 0.45 ? vec3(0.54, 0.52, 0.58) : lm < 0.62 ? vec3(0.56, 0.77, 0.96) : vec3(0.96, 0.95, 0.92);
      else if (hp < u_season.x) color = lm < 0.3 ? vec3(0.42, 0.27, 0.15) : lm < 0.45 ? vec3(0.72, 0.31, 0.10) : lm < 0.62 ? vec3(0.94, 0.54, 0.14) : vec3(1.0, 0.82, 0.29);
    }
    // round shadows under whoever is standing on this
    if ((flags & 6) == 0) for (int i = 0; i < 16; i++) { if (i >= u_shn) break; vec4 s4 = u_sh[i]; if (distance(pos.xz, s4.xy) < s4.w && pos.y > s4.z - 0.35 && pos.y < s4.z + 0.55) {   // the shadow is a darker colour of the same family, never a tint that lands on some other hue
      float lm = dot(color, vec3(0.3, 0.59, 0.11)); color = color.g - max(color.r, color.b) > 0.06 ? (lm > 0.62 ? vec3(0.227, 0.478, 0.235) : vec3(0.118, 0.29, 0.204)) : color * 0.45; break; } }
    for (int i = 0; i < 4; i++) { vec4 wc = u_wc[i], wd = u_wd[i]; if (wc.w > 0.0 && abs(pos.y - wc.y - 0.35) < 1.2) { vec2 ab = wd.zw - wc.xz; float tt = wd.y < 0.5 ? 0.0 : clamp(dot(pos.xz - wc.xz, ab) / max(dot(ab, ab), 0.001), 0.0, 1.0), dd = distance(pos.xz, wc.xz + ab * tt);
      if (dd < wc.w) { bool rim = dd > wc.w - 0.2 || (wd.y > 0.5 && (tt < 0.02 || tt > 0.98)), fill = wd.y < 0.5 ? dd < wc.w * wd.x : tt < wd.x; color = rim ? vec3(1.0, 0.64, 0.3) : mix(color, vec3(0.84, 0.17, 0.15), fill ? 0.62 : 0.26); } } }
    // whatever stands between you and the eye is simply not drawn
    vec3 rel = pos - vec3(u_actor.x, u_actor.w + 0.9, u_actor.y); float al = dot(rel, u_camdir), pr2 = length(rel - al * u_camdir);
    vec2 hc = normalize(u_camdir.xz + vec2(0.0, 1e-5));   // (only what is on the eye's side of you: a wall you have your back to is behind you however tall it is, and stays whole)
    if (al > 0.4 && dot(rel.xz, hc) > 0.2 + 0.25 * hs && pos.y > u_actor.w + u_cut.y && pr2 < u_cut.x - 0.4 * hs) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    // and, underground, whatever stands well to the eye's side of you is cut down to knee height right across: the back of the next
    // room's wall, its railings and its statues would otherwise fill the bottom of the picture
    if (u_slice > 0.0 && dot(rel.xz, hc) > u_slice + 0.8 * hv && pos.y > u_actor.w + u_cut.y) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    // What lies under the water (a reflection, the bed) is seen only through water: the line from the eye to it has to cross the
    // surface where there is water, inside the lit circle. Otherwise it would hang in the dark under the edge of the world.
    // And a reflection goes when the thing it is the reflection of has been cut away.
    if (!pv && pos.y < u_wl - 0.02 && u_eye.y > u_wl + 0.1 && !(pos.x > u_pit.x && pos.x < u_pit.y && pos.z > u_pit.z && pos.z < u_pit.w)) { vec3 dd = pos - u_eye; vec2 q = u_eye.xz + dd.xz * ((u_wl - u_eye.y) / dd.y);
      if (distance(q, u_rev.xy) > u_rbox.x - 0.3 || (u_ecoOn > 0.5 && texelFetch(u_eco, ivec2(clamp(floor(q) + vec2(80.0, 208.0), vec2(0.0), vec2(159.0, 287.0))), 0).a * 25.5 - 8.0 > u_wl - 0.03)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
      vec3 rs = vec3(pos.x, 2.0 * u_wl - pos.y, pos.z) - vec3(u_actor.x, u_actor.w + 0.9, u_actor.y); float as2 = dot(rs, u_camdir);
      if ((flags & 1) != 0 && rs.y + 0.9 > u_cut.y && (as2 > 0.4 && length(rs - as2 * u_camdir) < u_cut.x || u_slice > 0.0 && dot(rs.xz, hc) > u_slice)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; } }
  }
  cov *= sc * sc;

  vec4 cam = u_view * vec4(pos, 1.0);
  if (cam.z > -u_near) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
${r&&!s?"  v_waterAxial = -cam.z;":""}
${g?"  v_envAxial = -cam.z;":""}
  vec4 clip = u_proj * cam;
  ${D?"if (u_surfacePeel) surfaceOrderVertex(record, FM, mat3(u_view), cov, cam.xyz, (flags & 4) != 0);":""}
  ${d?`
  vec4 nearGlass = u_proj * vec4(cam.xy, min(cam.z + u_glassTolerance, -u_near), cam.w);
  v_glassNearDepth = nearGlass.z / nearGlass.w * 0.5 + 0.5;`:""}
  ${l||f?"v_policySlot = contributionSlot(a_index);":""}
  ${f?"if (u_idx < 2.5) placeMask(a_index, v_policySlot, pos, cam.xyz, abs(determinant(FM)) > 1e-8 ? inverse(FM) : mat3(1.0), mat3(u_view));":""}
  ${!s||d||L?`v_ownerDepth = ${d||L?"":"u_idx > 1.5 ? "}clip.z / clip.w * 0.5 + 0.5${d||L?"":" : 0.0"};`:""}
  ${I?"v_gaussianMaterial = 0;":""}
  ${F!==void 0?`
  if (u_idx < 0.5 && record < u_gaussianCount${o?" && a_instance == 0":""}) {
    vec3 ray = u_ortho > 0.5 ? -vec3(u_view[0].z, u_view[1].z, u_view[2].z) : pos - u_eye;
    color = gaussianRgb(record, ray);
    ${I?"color = shadeGaussianMaterial(record, ray, color);":""}
    color0 = color;
  }`:""}
  float dn = clamp((-cam.z - u_fogp.z) / (u_fogp.w - u_fogp.z), 0.0, 1.0);
  if (u_lampN > 0 && (flags & 22) == 0 && alpha >= 1.0) {
    float tr = cov[0][0] + cov[1][1] + cov[2][2], pp = tr / 2.4253, add = 0.0;   // (a dab is a disc, thin the way it faces: from its shape, how squarely it faces a light)
    for (int i = 0; i < 8; i++) { if (i >= u_lampN) break; vec4 Lq = u_lamp[i]; vec3 dl = Lq.xyz - pos; float d2 = dot(dl, dl);
      if (d2 < Lq.w * Lq.w) { float fa = 1.0 - sqrt(d2) / Lq.w, nd = sqrt(clamp(dot(dl, (cov - mat3(pp)) * dl) / (-0.5747 * pp * max(d2, 1e-4)), 0.0, 1.0)); add += fa * fa * u_lamps[i] * (0.3 + 0.7 * nd); } }
    if (add > 0.0) { float hb = fract(sin(dot(floor(pos.xyz / 0.22), vec3(12.9898, 78.233, 37.719))) * 43758.5453); int steps = int(floor(add * u_lampGain + (hb - 0.5) * 0.5)); v_lit = clamp(add * 1.8, 0.0, 1.0);   // (how lit it is also goes to the last pass, which shows lit things in the colours they have by day)
      if (steps > 0) { int ci = -1; for (int k = 0; k < u_lpal.length(); k++) { vec3 dc = abs(color - u_lpal[k]); if (max(dc.r, max(dc.g, dc.b)) < 0.5 / 255.0) { ci = k; break; } }
        if (ci >= 0) { if (!stat) steps = min(steps, 1);   /* (whoever carries the light is not washed out by it) */
          for (int k = 0; k < 3; k++) { if (k >= steps) break; ci = clamp(u_lup[ci], 0, u_lpal.length() - 1); } color = u_lpal[ci]; color0 = color; } } } }
  bool plain = color == color0 && (kraw & 32768) == 0; float fogk = (flags & 2) == 0 && u_fogp.y > 0.0 && u_fogp.x < 1.0 ? smoothstep(u_fogp.x, 1.0, dn) * u_fogp.y : 0.0;   // (smoothstep from 1 to 1 is undefined: some cards give NaN, a black pixel)
  ${j?"v_pbrCenter=pos;v_pbrPigment.a=fogk;":""}
  ${x?`
  ivec2 opticalUV = ivec2((a_index & 511) * 3, a_index >> 9);
  v_optical = texelFetch(u_optical, opticalUV, 0);
  v_scatterTint = texelFetch(u_optical, opticalUV + ivec2(1,0), 0).xyz;
  v_reflectTint = texelFetch(u_optical, opticalUV + ivec2(2,0), 0).xyz;
  v_opticalFog = v_optical.w > 0.5 ? fogk : 0.0;
  fogk -= v_opticalFog;`:""}
  ${v?"v_relight = relightAt(a_index); if (v_relight.w > 0.0) { v_relight.w += fogk; fogk = 0.0; }":""}
  if (fogk > 0.0) color = mix(color, u_fog, fogk);   // distance haze
  vec3 colorF = color;
  int coverage = u_splatCoverage;
  ${m?`
  int encodedCoverage = int(v_pixelStyle.x / ${O}.0);
  if (encodedCoverage > 0) coverage = encodedCoverage - 1;
  v_pixelStyle.x = mod(v_pixelStyle.x, ${O}.0);
  if (!u_materialStylesOn) v_pixelStyle.xy = vec2(0.0);`:""}
  bool continuous = coverage == ${q} && alpha >= 1.0 && (kraw & ${Y}) == 0 && v_paint == 0
    ${x?"&& v_optical.w < 0.5":""}${A?" && !hasFootprint":""};
  v_coverage = continuous ? ${q} : (coverage == ${W} ? ${W} : 0);
  v_depth = coverage == ${W} || (flags & 1) != 0 ${x?"|| v_optical.w > 0.5":""} ? -1.0 : dn;
  ${P?`
  bool filtered = kind == 0 && !continuous && v_paint == 0 && (alpha < 1.0 || coverage == ${W} || u_gaussianFilter.z > 0.5)
    ${A?"&& !hasFootprint":""} ${x?"&& v_optical.w < 0.5":""};
  v_gaussianGain = filtered ? 1.0 : -1.0;
  v_gaussianX = v_gaussianY = v_gaussianZ = vec4(0.0);
  `:""}
  float iz = -1.0 / cam.z;
  vec2 lim = 1.3 * 0.5 * u_viewport / u_focal;
  float tx = ${P?"filtered ? cam.x : ":""}clamp(cam.x * iz, -lim.x, lim.x) / iz;
  float ty = ${P?"filtered ? cam.y : ":""}clamp(cam.y * iz, -lim.y, lim.y) / iz;
  // Jacobian of the perspective projection, then covariance into screen space
  mat3 J = u_ortho > 0.5 ? mat3(u_focal, 0.0, 0.0,   0.0, u_focal, 0.0,   0.0, 0.0, 0.0)   // (orthographic: u_focal is pixels to a unit)
    : mat3(u_focal * iz, 0.0, 0.0,   0.0, u_focal * iz, 0.0,   u_focal * tx * iz * iz, u_focal * ty * iz * iz, 0.0);
  mat3 T = J * mat3(u_view);
  ${k?y0:""}
  ${T?e0:""}
  mat3 c2 = T * cov * transpose(T);
  ${U?`
  if (u_contourStage == 1) {
    vec2 center = clip.xy / clip.w;
    vec3 screenCov = vec3(c2[0][0], c2[0][1], c2[1][1]);
    projectGrid(center, screenCov, continuous, false, u_viewport, 2.0, highBounds, highConic);
    projectGrid(center, screenCov * 0.25, continuous, snap, u_viewport * 0.5, 1.0, nativeBounds, nativeConic);
    ${oe}
    ${$}
    contourColor = vec4(min(color, 1.0), alpha);
    contourDepth = vec4(v_depth, v_lit, float((flags & 16) != 0), float(v_paint));
    contourStyle = vec4(v_ix, float(v_coverage), v_as, v_ast);
    gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
    return;
  }`:""}
  float variance = continuous ? ${K} * u_materialGridScale * u_materialGridScale : u_dilate;
  ${P?`
  if (filtered) {
    variance = u_gaussianFilter.x*u_materialGridScale*u_materialGridScale;
    if (mod(u_gaussianFilter.y,2.0)>0.5) v_gaussianGain=gaussianOpacity(vec3(c2[0][0],c2[0][1],c2[1][1]),variance);
  }`:""}
  float A = c2[0][0] + variance, B = c2[0][1], C = c2[1][1] + variance;
  ${b?`
  v_detailTexture = 1.0;
  v_detailGeometry = 1.0;
  if (u_detailGeometry.y > u_detailGeometry.x && detailStroke(kraw) && v_paint == 0
      ${x?"&& v_optical.w < 0.5":""}) {
    v_detailGeometry = detailWeight(u_detailGeometry,detailGeometryPixels(c2[0][0],B,c2[1][1],u_materialGridScale));
    if (v_detailGeometry <= 0.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
  }`:""}
  float det = A * C - B * B;
  if (det <= 0.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
  v_conic = vec3(C, -B, A) / det;
  ${A?`
  v_footprintZ=vec2(cam.z,0.0);v_footprintPlane=vec4(0.0);
  if(hasFootprint){
    if(surfaceBrush){
      if(footprintSettings.z>0.5){
        vec3 frameU=mat3(u_view)*FM*brush0.yzw*sc,frameV=mat3(u_view)*FM*brush1.xyz*sc;
        vec3 normal=normalize(cross(frameU,frameV));
        v_footprintPlane=vec4(normal,dot(normal,cam.xyz));v_footprintZ.y=1.0;
      }
      brushU=(T*FM*brush0.yzw*sc).xy;brushV=(T*FM*brush1.xyz*sc).xy;
      float area=brushU.x*brushV.y-brushU.y*brushV.x;
      if(abs(area)<1e-10){gl_Position=vec4(2.0,2.0,2.0,1.0);return;}
      vec4 inv=vec4(brushV.y,-brushV.x,-brushU.y,brushU.x)/area;
      v_footprintMap=vec4(footprintMap.x*inv.x+footprintMap.y*inv.z,footprintMap.x*inv.y+footprintMap.y*inv.w,
        footprintMap.z*inv.x+footprintMap.w*inv.z,footprintMap.z*inv.y+footprintMap.w*inv.w);
    }else{
      float root=sqrt(det),den=1.1774100225154747*root*sqrt(A+C+2.0*root);
      vec3 inv=vec3(C+root,-B,A+root)/den;
      v_footprintMap=vec4(footprintMap.x*inv.x+footprintMap.y*inv.y,footprintMap.x*inv.y+footprintMap.y*inv.z,
        footprintMap.z*inv.x+footprintMap.w*inv.y,footprintMap.z*inv.y+footprintMap.w*inv.z);
    }
  }else v_footprintMap=vec4(0.0);
  `:""}
  ${s||y?`
  // Condition axial depth on pixel offset using projected Gaussian covariance.
  vec3 back = vec3(u_view[0].z, u_view[1].z, u_view[2].z);
  vec3 crossDepth = cov * back;
  vec2 depthCov = -(T * crossDepth).xy;
  `:""}
  ${s?"v_portalDepth = vec3(-cam.z, mat2(v_conic.x, v_conic.y, v_conic.y, v_conic.z) * depthCov);":""}
  ${y?`
  float pureDet = c2[0][0] * c2[1][1] - B * B;
  vec3 sectionConic = pureDet > 1e-8 * max(1.0, c2[0][0] * c2[1][1])
    ? vec3(c2[1][1], -B, c2[0][0]) / pureDet : v_conic;
  vec2 sectionSlope = mat2(sectionConic.x, sectionConic.y, sectionConic.y, sectionConic.z) * depthCov;
  v_sectionSample = vec4(-cam.z, sectionSlope, 3.0 * sqrt(max(0.0, dot(back, crossDepth))));
  `:""}
  vec2 ext = min(${A?"(hasFootprint?footprintSettings.y:3.0)":"3.0"} * sqrt(vec2(A, C)), vec2(2048.0));
  ${A?"if(hasFootprint&&surfaceBrush)ext=min(vec2(2048.0),max(ext,(abs(brushU)+abs(brushV))*footprintSettings.y/1.1774100225154747));":""}
  ${A?`if(hasFootprint&&surfaceBrush&&footprintSettings.z>0.5&&u_ortho<0.5){
    // Bound the perspective-projected physical chart, not its center Jacobian.
    vec2 middle=clip.xy/clip.w*u_viewport*0.5;
    float reach=footprintSettings.y/1.1774100225154747;
    for(int k=0;k<4;k++){
      float a=(k==0||k==3)?-1.0:1.0,b=k<2?-1.0:1.0;
      vec3 corner=cam.xyz+mat3(u_view)*FM*(brush0.yzw*a+brush1.xyz*b)*sc*reach;
      vec4 projected=u_proj*vec4(corner,1.0);
      ext=max(ext,corner.z>=-0.0001?vec2(2048.0):min(vec2(2048.0),abs(projected.xy/projected.w*u_viewport*0.5-middle)));
    }
  }`:""}
  vec2 ndc = clip.xy / clip.w;
  ${P?`
  if (filtered && u_gaussianFilter.y >= 2.0 && u_ortho < 0.5) {
    vec3 center = vec3(cam.xy,-cam.z);
    mat3 cameraBasis = mat3(u_view);
    cameraBasis[0].z *= -1.0;
    cameraBasis[1].z *= -1.0;
    cameraBasis[2].z *= -1.0;
    mat3 shape = cameraBasis * cov * transpose(cameraBasis);
    float blur = variance*pow(center.z/u_focal,2.0);
    shape[0][0] += blur;
    shape[1][1] += blur;
    mat3 inverseL = gaussianFactor(shape);
    mat3 rows = transpose(inverseL);
    v_gaussianX = vec4(rows[0],dot(rows[0],center));
    v_gaussianY = vec4(rows[1],dot(rows[1],center));
    v_gaussianZ = vec4(rows[2],dot(rows[2],center));
    vec2 halfViewport = u_viewport*0.5, lo=-halfViewport, hi=halfViewport;
    if (center.z - 3.0*sqrt(shape[2][2]) > u_near) {
      vec2 bx=gaussianLimits(center.x,center.z,shape[0][0],shape[0][2],shape[2][2],u_focal);
      vec2 by=gaussianLimits(center.y,center.z,shape[1][1],shape[1][2],shape[2][2],u_focal);
      lo=max(lo,vec2(bx.x,by.x)); hi=min(hi,vec2(bx.y,by.y));
    }
    if(any(lessThanEqual(hi,lo))){ gl_Position=vec4(2,2,2,1); return; }
    ndc=(lo+hi)/u_viewport;
    ext=(hi-lo)*0.5;
  }`:""}
  if (snap${P?" && !filtered":""}) { vec2 px = floor((ndc * 0.5 + 0.5) * u_viewport) + 0.5; ndc = px / u_viewport * 2.0 - 1.0; }
  vec2 extN = ext * 2.0 / u_viewport;
  if (any(greaterThan(abs(ndc) - extN, vec2(1.0)))) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
  v_d = a_corner * ext;
  ${oe}
  if (${o?"a_instance == 0 && ":""}u_fineOn > 0.5 && plain && color == colorF) {   // (a dab that has been recoloured since it was baked, by anything, is drawn plain)
    ivec2 fq = ivec2((a_index & 511) * 3, row); vec4 f1 = texelFetch(u_fine, fq + ivec2(1, 0), 0), f2 = texelFetch(u_fine, fq + ivec2(2, 0), 0);
    if (f2.w > 0.5 && f1.w == t1.w) { vec3 pu = T * (FM * f1.xyz) * sc, pw = T * (FM * f2.xyz) * sc; float dt = pu.x * pw.y - pw.x * pu.y;
      if (abs(dt) > 1e-4 * (abs(pu.x * pw.y) + abs(pw.x * pu.y) + 1e-9)) {
        ${b?`if (u_detailTexture.y > u_detailTexture.x) v_detailTexture =
          detailWeight(u_detailTexture,detailTexturePixels(pu.xy,pw.xy,u_materialGridScale));`:""}
        v_fm = vec4(pw.y, -pw.x, -pu.y, pu.x) / dt; v_ft = texelFetch(u_fine, fq, 0); v_fk = fogk; } } }
  ${m?`
  int styleCode = int(v_pixelStyle.y);
  if (!plain || color != colorF || v_lit > 0.0 ||
      (u_materialPatterned && (styleCode & 1024) != 0) ||
      t1.w != (fract(v_pixelStyle.y) >= 0.25 ? v_pixelStyle.w : v_pixelStyle.z)) v_pixelStyle.y = 0.0;
  v_pixelFog = fogk;`:""}
  ${E?`facingVertex(color == colorF ? record : -1, FM, u_view,
    alpha >= 1.0 && v_depth >= 0.0, fogk);`:""}
  v_color = vec4(min(color, 1.0), alpha);
  v_gl = (flags & 16) != 0 ? 1.0 : 0.0;   // glass
  ${$}

${e?e.vsMain:""}  gl_Position = vec4(ndc + a_corner * extN, u_geometryDepth ? clip.z/clip.w : 0.0, 1.0);
}`,G=`#version 300 es
precision highp float; precision highp int;
${z?fh:""}
${I?Mh:""}
${D?$h:""}
${h?`flat in int v_spriteLod; uniform vec2 u_spriteLodGrid;
${h}`:""}
${A?"uniform highp sampler2D u_footprintAtlas; uniform float u_footprintColumns; flat in vec4 v_footprintMap; flat in vec2 v_footprintStyle, v_footprintZ; flat in vec4 v_footprintPlane;":""}
in vec2 v_d; in vec3 v_conic; in vec4 v_color; in float v_depth; flat in int v_coverage;
${P?"uniform vec4 u_gaussianFilter; flat in vec4 v_gaussianX,v_gaussianY,v_gaussianZ; flat in float v_gaussianGain;":""}
${b?"flat in float v_detailGeometry, v_detailTexture;":""}
${s?"flat in vec3 v_portalDepth; uniform vec4 u_splatPlane, u_portalCoverPlane;":""}
${!s||d||L?"flat in float v_ownerDepth;":""}
${s||y||A?"uniform mat4 u_proj;":""}
${s||y||A||E||j?"uniform float u_ortho;":""}
${E?E.splatFragmentGLSL:""}
${A||E||P||j?"uniform float u_focal;":""}
${P&&!y?"uniform float u_near;":""}
${A&&!y?"uniform bool u_geometryDepth;":""}
${y?y+`
flat in vec4 v_sectionSample;
uniform mat4 u_view;
uniform vec4 u_fogp;
uniform float u_near;
uniform bool u_geometryDepth;`:""}
in float v_gl; in float v_as; in float v_ast;
${e?e.fsDecl:`uniform float u_gly;
`}uniform float u_crisp, u_hard;
flat in vec4 v_fm; flat in vec4 v_ft; flat in float v_fk; flat in float v_lit; flat in float v_ix; uniform vec3 u_fpal[${_r}]; uniform vec3 u_fog;
${m||j?"uniform float u_materialGridScale;":""}
${m?`flat in vec4 v_pixelStyle; flat in float v_pixelFog;
${V0}`:""}
uniform float u_idx, u_gaussianNormalCutoff;
uniform bool u_paintPass,u_historyOwner; flat in int v_paint;
${L?"uniform highp sampler2D u_meshDepthProxy;":""}
${M?"uniform bool u_coverageVotePass;":""}
${S?eh:""}
${v?"flat in vec4 v_relight;":""}
${x?"flat in vec4 v_optical; flat in vec3 v_scatterTint, v_reflectTint; flat in float v_opticalFog;":""}
layout(location=0) out vec4 o;
layout(location=1) out vec4 od;
${d&&!r?"vec4 oa;":"layout(location=2) out vec4 oa;"}
${d?`layout(location=${r?3:2}) out vec4 o_back;
layout(location=${r?4:3}) out vec4 o_through;
uniform highp sampler2D u_glassBoundary;
flat in float v_glassNearDepth;
float glassDepth(vec4 sampleDepth) {
  return dot(floor(sampleDepth.rgb*255.0+0.5),vec3(1.0,256.0,65536.0)) / 16777215.0;
}`:""}
${r||s||g||y||A||E||P||j?"uniform vec2 u_viewport;":""}
${j?`
flat in vec4 v_pbrRow,v_pbrPigment;
flat in vec3 v_pbrCenter;
flat in int v_pbrIndex;
uniform mat4 u_pbrView;
uniform float u_pbrReach;
${j}
PbrTap pbrSplatTap(vec2 pixel,vec3 normal){
  vec2 screen=(pixel-u_viewport*.5)/u_focal;
  mat3 toWorld=transpose(mat3(u_pbrView));
  bool ortho=u_ortho>0.5;
  vec3 ray=ortho?vec3(0,0,-1):vec3(screen,-1);
  vec3 origin=ortho?vec3(screen,0):vec3(0);
  vec3 direction=toWorld*ray, from=toWorld*(origin-u_pbrView[3].xyz);
  vec3 point=v_pbrCenter;
  float facing=dot(normal,direction);
  if(abs(facing)>1e-7){
    float travel=dot(normal,point-from)/facing;
    float centerDepth=-(u_pbrView*vec4(point,1)).z;
    if(travel>=0.0&&abs(travel-centerDepth)<=u_pbrReach)point=from+travel*direction;
  }
  return PbrTap(point,normal,normal,-direction,1.0);
}
`:""}
${g?Fr(p)+"flat in float v_envAxial;":""}
${s||y?W0:""}
${A?w:""}
${T?t0:""}
${k?w0.replace("/*SCREEN_PRINT*/",R??"vec3 screenPrintShade(int start,vec2 uv,vec3 rgb,float footprint,float light){return rgb;}"):""}
${N0(u)}
${l||f?`${xc}flat in int v_policySlot;`:""}
${l?`uniform vec3 u_pal[${_r}], u_out[${_r}]; uniform int u_n;
uniform float u_toneOn, u_grade;
uniform vec2 u_lookGrid, u_lookViewportScale;
${ju}`:""}
${f?yc+Lu(c).replaceAll("LOOK_IO","in")+G0(c):""}
${r?ka(a,i,n)+(s?"":"flat in float v_waterAxial;"):""}
void main(){
  ${D?"gl_FragDepth = gl_FragCoord.z;":""}
  ${h?"if(!spriteGeometry(v_spriteLod,gl_FragCoord.xy*u_spriteLodGrid))discard;":""}
${e?e.fsMain:""}  float power = -0.5 * (v_conic.x * v_d.x * v_d.x + v_conic.z * v_d.y * v_d.y) - v_conic.y * v_d.x * v_d.y;
  ${P?`
  if (v_gaussianX.x>0.0) {
    vec3 ray=vec3((gl_FragCoord.xy-u_viewport*.5)/u_focal,1.0);
    vec3 v=vec3(dot(v_gaussianX.xyz,ray),dot(v_gaussianY.xyz,ray),dot(v_gaussianZ.xyz,ray));
    vec3 p=vec3(v_gaussianX.w,v_gaussianY.w,v_gaussianZ.w);
    float depth=clamp(dot(v,p)/dot(v,v),u_near,u_gaussianFilter.w);
    vec3 d=p-v*depth;
    power=-.5*dot(d,d);
  }`:""}
  ${A?`
  bool shaped=v_footprintStyle.x>0.0;
  bool footprintPlane=v_footprintZ.y>0.5;
  float footprintAxial=0.0,footprintDepth=gl_FragCoord.z;
  gl_FragDepth=gl_FragCoord.z;
  if(footprintPlane){
    vec2 pixel=(gl_FragCoord.xy-u_viewport*0.5)/u_focal;
    vec3 rayOrigin=u_ortho>0.5?vec3(pixel,0.0):vec3(0.0);
    vec3 rayDirection=u_ortho>0.5?vec3(0.0,0.0,-1.0):vec3(pixel,-1.0);
    float denominator=dot(v_footprintPlane.xyz,rayDirection);
    if(abs(denominator)<1e-10)discard;
    float distance=(v_footprintPlane.w-dot(v_footprintPlane.xyz,rayOrigin))/denominator;
    footprintAxial=distance;
    if(distance<=0.0)discard;
    vec4 projected=u_proj*vec4(0.0,0.0,-distance,1.0);
    footprintDepth=projected.z/projected.w*0.5+0.5;
    if(footprintDepth<0.0||footprintDepth>1.0)discard;
    if(u_geometryDepth)gl_FragDepth=footprintDepth;
  }
  float profile;
  if(shaped){
    vec2 point=vec2(dot(v_footprintMap.xy,v_d),dot(v_footprintMap.zw,v_d));
    if(footprintPlane&&u_ortho<0.5)point*=footprintAxial/-v_footprintZ.x;
    float distance=footprintDistance(u_footprintAtlas,v_footprintStyle.x,u_footprintColumns,point);
    profile=footprintCoverage(distance,v_footprintStyle.y);
  }else {if(power>0.0||power < -4.5)discard;profile=exp(power);}
  float g=v_color.a*profile;
  `:`if (power > 0.0 || power < -4.5) discard;
  float g = v_color.a * exp(power);`}
  ${P?"if(v_gaussianGain>=0.0)g*=v_gaussianGain;":""}
  bool continuous = v_coverage == ${q};
  float surfaceAlpha = continuous ? smoothstep(${ae}, ${te.toFixed(2)}, g) : 0.0;
  ${x?"bool hasOptical = v_optical.w > 0.5; if (hasOptical && v_optical.x == 0.0) discard;":""}
  ${y?`
  float sectionAxial = ${A?"footprintPlane?footprintAxial:":""}v_sectionSample.x + clamp(dot(v_sectionSample.yz, v_d), -v_sectionSample.w, v_sectionSample.w);
  if (sectionAxial < u_near) discard;
  vec3 inView = axialPosition(gl_FragCoord.xy, sectionAxial, u_viewport);
  vec3 inWorld = transpose(mat3(u_view)) * (inView - u_view[3].xyz);
  float margin = sectionMargin(inWorld, sectionAxial);
  if (margin < 0.0) discard;
  float cutInk = sectionInk(margin);
  vec4 sectionProjected = u_proj * vec4(inView,1.0);
  float sectionZ = sectionProjected.z / sectionProjected.w * 0.5 + 0.5;
  gl_FragDepth = u_geometryDepth ? clamp(sectionZ,0.0,1.0) : gl_FragCoord.z;
  float sectionDepth = clamp((sectionAxial - u_fogp.z) / (u_fogp.w - u_fogp.z), 0.0, 1.0);
  `:""}
  ${s?`
  float axial = v_portalDepth.x + dot(v_portalDepth.yz, v_d);
  bool clipped = any(notEqual(u_splatPlane.xyz, vec3(0.0))) || any(notEqual(u_portalCoverPlane.xyz, vec3(0.0)));
  if (clipped) {
    vec4 at = vec4(axialPosition(gl_FragCoord.xy, axial, u_viewport), 1.0);
    if (axial <= 0.0 || dot(u_splatPlane, at) < 0.0 || dot(u_portalCoverPlane, at) < 0.0) discard;
  }
  `:""}
  ${L?"":pe}
  ${z?`
  ${y||A?"":"gl_FragDepth=gl_FragCoord.z;"}
  float proxyDepth = v_depth, proxyGain = 1.0;
  bool proxyOwnsDepth = false;
  if (v_gaussianProxy > 0) {
    int layer=(v_gaussianProxy&15)-1, role=v_gaussianProxy>>4;
    vec4 surface=texelFetch(u_gaussianProxyLayers,ivec3(ivec2(gl_FragCoord.xy*u_proxyGrid),layer),0);
    bool hit=surface.r>0.0;
    if (role==2 && !hit) discard;
    if (hit && role==3) {
      proxyOwnsDepth=true;
      proxyDepth=dot(round(surface.ba*255.0),vec2(256,1))/65535.0;
      vec4 p=u_proxyProjection*vec4(0,0,-mix(u_proxyDepthRange.x,u_proxyDepthRange.y,proxyDepth),1);
      gl_FragDepth=p.z/p.w*0.5+0.5;
    }
    if (hit && role==4) proxyGain=proxyLighting(proxyNormal(surface.rg),u_proxyLights[layer]);
  }
  `:""}
  ${L?`
  float meshSampleDepth=${z?"proxyOwnsDepth?gl_FragDepth:":""}
    ${y?"sectionZ":A?"(footprintPlane?footprintDepth:v_ownerDepth)":"v_ownerDepth"};
  float meshLimit=texelFetch(u_meshDepthProxy,ivec2(gl_FragCoord.xy),0).r;
  if(meshLimit<1.0&&meshSampleDepth>meshLimit+2e-7)discard;
  `:""}
  ${L?pe:""}
  ${d?`
  ${y||A?"":"gl_FragDepth = gl_FragCoord.z;"}
  if (u_idx > 2.5) {
    if (v_gl < 0.5 || g ${x?"* (hasOptical ? v_optical.x : 1.0)":""} < 0.004) discard;
    float depth = ${y?"sectionZ":A?"(footprintPlane?footprintDepth:v_ownerDepth)":"v_ownerDepth"};
    float z = round(clamp(depth,0.0,1.0)*16777215.0);
    gl_FragDepth = clamp(depth,0.000001,1.0);
    o = vec4(mod(z,256.0),mod(floor(z/256.0),256.0),floor(z/65536.0),255.0)/255.0;
    return;
  }`:""}
  ${s?`
  if (u_idx > 1.5) {
    if (v_coverage == ${W} || v_color.a < 0.5 || (continuous ? surfaceAlpha <= 0.5 : g < 0.38)${x?" || hasOptical":""}) discard;
    o = vec4(1.0); od = vec4(0.0); oa = vec4(0.0);
    return;
  }
  `:`
  if (u_idx > 1.5) {
    if (v_coverage == ${W} || v_color.a < 0.5 || (continuous ? surfaceAlpha <= 0.5 : g < 0.38)${x?" || hasOptical":""}) discard;
    float k = v_ix + 1.0, z = round(clamp(${y?"sectionZ":A?"(footprintPlane?footprintDepth:v_ownerDepth)":"v_ownerDepth"}, 0.0, 1.0) * 16777215.0);
    o = vec4(mod(k, 256.0), mod(floor(k / 256.0), 256.0), floor(k / 65536.0), 255.0) / 255.0;
    od = vec4(mod(z, 256.0), mod(floor(z / 256.0), 256.0), floor(z / 65536.0), 255.0) / 255.0;
    oa = vec4(0);
    return;
  }
  `}
  if (u_idx > 0.5) {
    // The owner pass keeps depth for engraved dabs and leaves their color to the paint pass.
    if (u_gaussianNormalCutoff > 0.0) {
      float alpha = continuous ? surfaceAlpha : contributionAlpha(power, v_color.a, false);
      if (alpha < u_gaussianNormalCutoff || v_depth < 0.0) discard;
    } else if (v_color.a < 1.0 ${z?"&& !proxyOwnsDepth":""} || (continuous ? surfaceAlpha <= 0.5 : g < 0.5) || v_depth < 0.0) discard;
    ${y?"if (cutInk > 0.0) { o = vec4(0.0); od = vec4(0.0); oa = vec4(0.0); return; }":""}
    ${T?r0:""}
    float k = ${k?"v_engravingSlot>0 ? 0.0 : ":""}v_ix + 1.0;
    o = vec4(mod(k, 256.0), mod(floor(k / 256.0), 256.0), floor(k / 65536.0), 255.0) / 255.0;
    od = vec4(0.0); ${f?`if (v_policySlot > 0) {${q0}}`:""}
    if(u_historyOwner){
      float key=v_ix+1.0;
      od=vec4(mod(key,256.),mod(floor(key/256.),256.),floor(key/65536.),255.)/255.;
    }
    float graphDepth = round(clamp(${z?"(proxyOwnsDepth ? proxyDepth : "+(y?"sectionDepth":"v_depth")+")":y?"sectionDepth":"v_depth"}, 0.0, 1.0) * 16777215.0);
    oa = vec4(mod(graphDepth,256.0), mod(floor(graphDepth/256.0),256.0), floor(graphDepth/65536.0),255.0)/255.0; ${d&&!r?"o_back = oa;":""} return; }
  bool solid = u_crisp > 0.5 && v_color.a >= 1.0 && v_coverage != ${W};
  float a = ${P?"v_gaussianGain>=0.0 ? min(.99,g) : ":""}continuous ? surfaceAlpha :
    (solid && u_hard > 0.5 ? (g > 0.5 ? 1.0 : 0.0) : contributionAlpha(power,v_color.a,solid));
  ${m?`
  if (!continuous && solid && u_hard < 0.5 && v_pixelStyle.x > 0.0) {
    float width = 0.36 * (2.0 - v_pixelStyle.x);
    a = 0.99 * (width > 0.0 ? smoothstep(0.5 - width, 0.5 + width, g) : step(0.5, g));
  }`:""}
  ${A?"if(shaped) a=min(.99,g);":""}
  ${b?"a *= v_detailGeometry;":""}
  if (a < ${P?"(v_gaussianGain>=0.0 && mod(u_gaussianFilter.y,2.0)>0.5 ? 0.0000152587890625 : 0.004)":"0.004"}) discard;
  ${S?`if(u_filterMatte){
    o=vec4(vec3(filterSoftness(int(v_ix))*a),a);od=vec4(0);oa=vec4(0);
    return;
  }`:""}
  vec3 rgb = v_color.rgb;
${m?`
  if ((v_fk < 0.0${b?" || v_detailTexture < 1.0":""}) && (int(v_pixelStyle.y) & 2048) != 0) {
    float rank = pixelStyleThreshold(int(v_pixelStyle.y) & 7, ivec2(gl_FragCoord.xy / u_materialGridScale));
    float pk = fract(v_pixelStyle.y) * 2.0 > rank ? v_pixelStyle.w : v_pixelStyle.z;
    vec3 shade = vec3(mod(pk, 256.0), mod(floor(pk / 256.0), 256.0), floor(pk / 65536.0)) / 255.0;
    rgb = mix(shade, u_fog, v_pixelFog);
  }`:""}
    if (v_fk >= 0.0) {   // inked detail: this pixel's own place on the dab's tile
    ivec2 ij = clamp(ivec2(floor(vec2(dot(v_fm.xy, v_d), dot(v_fm.zw, v_d)) * 2.0 + 2.0)), ivec2(0), ivec2(3));
    float f = ij.y == 0 ? v_ft.x : ij.y == 1 ? v_ft.y : ij.y == 2 ? v_ft.z : v_ft.w;
    int ci = int(mod(floor(f / (ij.x == 0 ? 1.0 : ij.x == 1 ? 64.0 : ij.x == 2 ? 4096.0 : 262144.0)), 64.0));
    vec3 tile = mix(u_fpal[ci], u_fog, v_fk);
    rgb = ${b?"mix(rgb, tile, v_detailTexture)":"tile"}; }
${E?"rgb = facingFragment(rgb, u_fog, u_viewport, u_focal, u_ortho > 0.5);":""}
${v?"if (v_relight.w > 0.0) rgb = mix(min(vec3(1.0), rgb * v_relight.xyz), u_fog, v_relight.w - 1.0);":""}
${j?`
  if(abs(v_pbrRow.w)>=1.0){
    vec3 normal=pbrDecodeNormal(v_pbrRow.xy);
    PbrTap center=pbrSplatTap(gl_FragCoord.xy,normal);
    PbrTap taps[4];
    if(pbrSampleSpecular)for(int j=0;j<4;j++){
      vec2 offset=pbrTapOffset(gl_FragCoord.xy,u_materialGridScale,j);
      taps[j]=pbrSplatTap(gl_FragCoord.xy+offset,normal);
      ${y?"if(sectionMargin(taps[j].position,sectionAxial)<0.0)taps[j].coverage=0.0;":""}
    }
    rgb=pbrShade(int(v_pbrRow.w),v_pbrPigment.rgb,normal,normal,vec3(0),center.view,center.position,pbrRestPoint(v_pbrIndex,center.position),
      fract(abs(v_pbrRow.w))*2.0,0.0,0.0,vec3(0),taps);
    rgb=mix(rgb,u_fog,${x?"hasOptical?0.0:":""}v_pbrPigment.a);
  }`:""}
${x?`
  if (hasOptical) {
    rgb = (v_scatterTint.x >= 0.0 ? v_scatterTint : rgb) * v_optical.y + v_reflectTint * v_optical.z;
    rgb = mix(rgb, u_fog, v_opticalFog);
    a *= v_optical.x;
    if (a < 0.004) discard;
  }`:""}
${k?"rgb=engravingShade(rgb,v_d);":""}
${l?`  if (v_policySlot > 0) {
    ivec2 p = ivec2(floor(gl_FragCoord.xy * u_lookViewportScale));
    p.y = int(u_lookGrid.y) - 1 - p.y;
    vec3 next = paletteRow(v_policySlot, rgb, p);
    float mask = ${f?"maskAt(v_policySlot)":"1.0"};
    if (mask < 1.0) {
      vec3 base = rgb;
      ${f?`if (u_constraintDefault > 0 && maskSettings(u_constraintDefault).x == 0.0)
        base = paletteRow(u_constraintDefault, rgb, p);`:""}
      next = mix(base, next, mask);
    }
    rgb = next;
  }`:""}
${y?"rgb = mix(rgb, u_sectionEdge.rgb, cutInk);":""}
${r?`  vec3 mark; rgb = waterPaint(rgb, gl_FragCoord.xy, u_viewport,
    ${y?"sectionAxial":s?"clipped ? axial : v_portalDepth.x":"v_waterAxial"}, mark);`:""}
  ${g?"rgb = envMedia(rgb, gl_FragCoord.xy, u_viewport, "+(y?"sectionAxial":"v_envAxial")+");":""}
  ${z?"rgb*=proxyGain;":""}
  ${M?`
  if(u_coverageVotePass){
    if(!solid||v_depth<0.0||v_gl>0.0||a<0.5)discard;
    float row=v_ix+1.0;
    float depth=round(clamp(v_depth,0.0,1.0)*65535.0);
    o=vec4(rgb,mod(depth,256.0)/255.0);
    od=vec4(mod(row,256.0),mod(floor(row/256.0),256.0),floor(row/65536.0),floor(depth/256.0))/255.0;
    oa=vec4(0);
    return;
  }
  `:""}

${I?Ph:""}
  if (u_paintPass) {
    // Every fragment attenuates the overlay behind it.
    bool overlay = v_paint != 0 ${x?"|| hasOptical":""};
    o = vec4(overlay ? rgb * a : vec3(0.0), a);
    od = vec4(overlay ? a : 0.0, 0.0, 0.0, a);
    return;
  }
  o = vec4(rgb * a, a);
  ${d?`vec4 pane = texelFetch(u_glassBoundary,ivec2(gl_FragCoord.xy),0);
  // Keep near-coplanar transparent contributions together through crossings.
  float splitDepth = v_depth < 0.0 || v_color.a < 1.0 ? v_glassNearDepth : ${y?"sectionZ":A?"(footprintPlane?footprintDepth:v_ownerDepth)":"v_ownerDepth"};
  bool behind = pane.a > 0.0 && splitDepth > glassDepth(pane)+0.0000001;
  o_back = behind ? o : vec4(0.0);
  o_through = pane.a > 0.0 && !behind ? vec4(0.0,0.0,0.0,a) : vec4(0.0);`:""}
  float a2 = (v_color.a >= 1.0 ${z?"|| proxyOwnsDepth":""}) && v_depth >= 0.0 ? a : 0.0;   // only solid splats write depth
  od = vec4(${z?"(proxyOwnsDepth ? proxyDepth : "+(y?"sectionDepth":"v_depth")+")":y?"sectionDepth":"v_depth"} * a2, v_gl * a * 0.5, v_lit * a2, a2);   // (green: how much glass lies over this pixel, in front of the last solid thing; a solid splat wipes it)
  ${D?`
  if (u_surfacePeel) {
    float axial;
    oa = surfacePeelKey(axial);
    od.r = clamp((axial - u_surfaceRange.x) / (u_surfaceRange.y - u_surfaceRange.x), 0.0, 1.0) * a2;
    return;
  }`:""}
  oa = ${r?"vec4(mark * a, a)":"vec4(v_as * a, v_ast * 0.25 * a, 0.0, a)"};
}`;return{vertex:ne,fragment:G}}var ju=`
// OKLab and matching coordinates mirror PixelLook.preparePalette.
vec4 paletteLab(vec3 rgb) {
  vec3 m = abs(rgb);
  vec3 c = sign(rgb) * mix(pow((m+.055)/1.055,vec3(2.4)),m/12.92,lessThanEqual(m,vec3(.04045)));
  vec3 lms = vec3(dot(vec3(.4122214708,.5363325363,.0514459929),c),
                  dot(vec3(.2119034982,.6806995451,.1073969566),c),
                  dot(vec3(.0883024619,.2817188376,.6299787005),c));
  lms = sign(lms)*pow(abs(lms),vec3(1.0/3.0));
  vec3 lab = vec3(dot(vec3(.2104542553,.7936177850,-.0040720468),lms),
                  dot(vec3(1.9779984951,-2.4285922050,.4505937099),lms),
                  dot(vec3(.0259040371,.7827717662,-.8086757660),lms));
  return vec4(lab,length(lab.yz));
}
float paletteLabDistance(vec4 a, vec4 b, int mode, float hue) {
  vec4 q = a-b;
  float distance = (mode == 2 ? 25.0 : 1.0)*q.x*q.x+dot(q.yz,q.yz);
  if (mode == 3) distance += 25.0*q.w*q.w;
  if (hue > 0.0) {
    vec2 d = a.yz/max(.04,a.w)-b.yz/max(.04,b.w);
    distance += hue*dot(d,d);
  }
  return distance;
}
bool paletteAccess(int slot, int row, int base) {
  int bits = int(texelFetch(u_constraintRows, ivec2(base + slot / 24, row), 0).a);
  return (bits & (1 << (slot % 24))) != 0;
}
vec3 paletteRow(int slot, vec3 inputColor, ivec2 p) {
  int row = slot - 1;
  vec4 settings = texelFetch(u_constraintRows, ivec2(0, row), 0);
  int count = int(settings.x), total = int(settings.y);
  vec3 bytes = floor(clamp(inputColor, 0.0, 1.0) * 255.0 + 0.5);
  const vec3 weight = vec3(0.30, 0.55, 0.15);
  vec3 gradedBytes = bytes, gradedReserve = vec3(0.0);
  bool hasGradedReserve = false;
  float mapping = texelFetch(u_constraintRows, ivec2(3, row), 0).a;
  if (mapping > 0.5 || (u_toneOn < 0.5 && u_grade > 0.5 && texelFetch(u_constraintRows, ivec2(2, row), 0).a > 0.5)) {
    int index = 0; float nearestDistance = 1e9;
    for (int i = 0; i < u_pal.length(); i++) {
      if (i >= u_n) break;
      vec3 d = inputColor - u_pal[i];
      float distance = dot(weight, d * d);
      if (distance < nearestDistance) { index = i; nearestDistance = distance; }
    }
    inputColor = mapping > 0.5 ? texelFetch(u_constraintRows, ivec2(u_constraintMap + index, row), 0).rgb : u_out[index];
    if (mapping > 1.5) { return inputColor; }
    gradedBytes = floor(clamp(inputColor, 0.0, 1.0) * 255.0 + 0.5);
  }
  int mode = int(texelFetch(u_constraintRows, ivec2(4, row), 0).a);
  vec4 inputLab = mode == 0 ? vec4(0.0) : paletteLab(inputColor);
  float hue = mode == 4 ? .49*smoothstep(.02,.06,inputLab.w) : 0.0;
  float firstDistance = 1e9;
  int bestSlot = 0;
  vec3 best = vec3(0.0), second = vec3(0.0);
  vec4 firstLab = vec4(0.0), secondLab = vec4(0.0);
  for (int i = 0; i < 48; i++) {
    if (i >= total) break;
    vec3 swatch = texelFetch(u_constraintRows, ivec2(i + 1, row), 0).rgb;
    if (i >= count) {
      vec3 code = floor(swatch * 255.0 + 0.5);
      if (all(equal(bytes, code))) { return swatch; }
      if (all(equal(gradedBytes, code))) { gradedReserve = swatch; hasGradedReserve = true; }
      if (!paletteAccess(i, row, 8)) continue;
    }
    vec3 d = inputColor - swatch;
    vec4 swatchLab = mode == 0 ? vec4(0.0) : texelFetch(u_constraintRows,ivec2(u_constraintLab+i,row),0);
    float distance = mode == 0 ? dot(weight,d*d) : paletteLabDistance(inputLab,swatchLab,mode,hue);
    if (distance < firstDistance) {
      best = swatch; firstDistance = distance; firstLab = swatchLab; bestSlot = i;
    }
  }
  if (hasGradedReserve) { return gradedReserve; }
  vec3 color = best;
  float amount = texelFetch(u_constraintRows, ivec2(1, row), 0).a;
  float gain = texelFetch(u_constraintRows, ivec2(7, row), 0).a;
  if (total < 2 || amount == 0.0 || gain <= 0.0 ||
      (bestSlot >= count && !paletteAccess(bestSlot, row, 10))) return color;
  ivec2 size = ivec2(settings.zw);
  float scale = texelFetch(u_constraintRows, ivec2(6, row), 0).a;
  ivec2 grid = ivec2(floor(vec2(p) / scale));
  int cell = (grid.y % size.y) * size.x + grid.x % size.x;
  float rank = texelFetch(u_constraintRows, ivec2(49 + cell / 4, row), 0)[cell & 3] / gain;
  if (rank >= .5) return color;
  int pairCount = int(texelFetch(u_constraintRows,ivec2(5,row),0).a)-1;
  int partner = -1;
  float secondDistance = 1e9;
  float lightness = mode == 0 ? -1.0 : clamp(inputLab.x,0.0,1.0);
  int entries = pairCount >= 0 ? pairCount : total;
  for (int i = 0; i < 256; i++) {
    if (i >= entries) break;
    int candidate = i;
    if (pairCount >= 0) {
      vec4 pair = texelFetch(u_constraintRows, ivec2(u_constraintPairs + i, row), 0);
      ivec2 slots = ivec2(pair.xy);
      candidate = slots.x == bestSlot ? slots.y : slots.y == bestSlot ? slots.x : -1;
      if (candidate < 0) continue;
      if (pair.z >= 0.0) {
        if (lightness < 0.0) lightness = clamp(paletteLab(inputColor).x, 0.0, 1.0);
        if (lightness < pair.z || lightness > pair.w) continue;
      }
    } else if (candidate == bestSlot || (candidate >= count && !paletteAccess(candidate, row, 10))) continue;
    vec3 rgb = texelFetch(u_constraintRows, ivec2(candidate + 1, row), 0).rgb;
    vec4 lab = mode == 0 ? vec4(0.0) : texelFetch(u_constraintRows, ivec2(u_constraintLab + candidate, row), 0);
    vec3 d = inputColor - rgb;
    float distance = mode == 0 ? dot(weight, d*d) : paletteLabDistance(inputLab, lab, mode, hue);
    if (distance < secondDistance || distance == secondDistance && candidate < partner) {
      partner = candidate;
      second = rgb;
      secondLab = lab;
      secondDistance = distance;
    }
  }
  if (partner < 0) return color;
  float threshold = .5+(rank-.5)*amount;
  if (mode != 0) {
    float reach = paletteLabDistance(firstLab,secondLab,mode,hue);
    return reach > 0.0 && .5*(firstDistance+reach-secondDistance) >= threshold*reach ? second : color;
  }
  vec3 delta = second-best;
  if (dot(weight*delta,inputColor-best) >= threshold*dot(weight,delta*delta)) color = second;
  return color;
}
`;function Ex(e,t){let r=t?ju.replace("float gain = texelFetch(u_constraintRows, ivec2(7, row), 0).a;","float gain = 1.0;").replace("ivec2 grid = ivec2(floor(vec2(p) / scale));",`ivec2 pixel=ivec2(p.x,textureSize(u_markWorld,0).y-1-p.y);
  vec4 rule=texelFetch(u_constraintRows,ivec2(u_constraintAnchor,row),0);
  vec3 placement=texelFetch(u_constraintRows,ivec2(u_constraintAnchor+1,row),0).xyz;
  int space=int(placement.x);
  gain=markGain(pixel,rule,space,scale,placement.yz);
  if(gain<=0.)return color;
  ivec2 grid=positiveGrid(markCoordinates(pixel,p,rule,space,scale),size);`):ju;return`${xc}${t?"uniform int u_constraintAnchor;":""}${r}
bool g_constrained = false;
${e?`${yc}
uniform highp sampler2D u_maskOwner;
vec3 defaultMaskColor(vec3 rgb, ivec2 p) {
  float th = (BAYER[(p.x & 3) + ((p.y & 3) << 2)] + 0.5) / 16.0 - 0.5;
  rgb = clamp(rgb + th * u_dither, 0.0, 1.0);
  int best = 0; float bd = 1e9;
  for (int i = 0; i < u_pal.length(); i++) {
    if (i >= u_n) break;
    vec3 d = rgb - u_pal[i];
    float dd = dot(d*d, vec3(0.30, 0.55, 0.15));
    if (dd < bd) { bd = dd; best = i; }
  }
  return u_grade > 0.5 ? u_out[best] : u_pal[best];
}`:""}
bool constrainPalette(ivec2 p, vec3 inputColor, out vec3 color) {
  int index = dabAt(p);
  if (index < 0) return false;
  int slot = contributionSlot(index);
  if (slot == 0) return false;
  ivec2 pos = ivec2(p.x, textureSize(u_idxTex, 0).y - 1 - p.y);
  color = paletteRow(slot,inputColor,pos);
  ${e?`if (maskSettings(slot).x != 0.0) {
    vec2 encoded = floor(texelFetch(u_maskOwner,p,0).rg * 255.0 + 0.5);
    float amount = dot(encoded, vec2(1.0,256.0)) / 65535.0;
    if (amount < 1.0) {
      vec3 base = u_constraintDefault > 0 && maskSettings(u_constraintDefault).x == 0.0 ?
        paletteRow(u_constraintDefault,inputColor,pos) : defaultMaskColor(inputColor,p);
      color = mix(base,color,amount);
    }
  }`:""}
  return true;
}`}function _c(e,{water:t=!1,airPockets:r=!1,layered:a=!1,atlas:i=!1,paletteConstraints:n=!1,masked:s=!1,contributions:o=!1,layeredGlass:l=!1,materialStyles:f=!1,environment:c=!1,emitterFog:d=!1,relighting:u=!1,packedTone:m=!1,cutaway:g,facingColors:p=!1,protectGaps:v=!1,marks:x=!1,patternedResolve:b=!0,coloredResolve:y=!0,paintResolve:_=!0}={}){let A=`
uniform highp sampler2D u_waterMask;
ivec2 waterPixel(ivec2 p) {
  vec3 mark = texelFetch(u_waterMask, p, 0).rgb;
  if (mark.x < 0.98) return p;
  int body = int(round(mark.y * 255.0)), code = int(round(mark.z * 255.0));
  ivec2 shift = ivec2(code % 9 - 4, code / 9 - 4);
  ivec2 dest = clamp(p + shift, ivec2(0), textureSize(u_waterMask, 0) - 1);
  vec3 other = texelFetch(u_waterMask, dest, 0).rgb;
  return other.x >= 0.98 && int(round(other.y * 255.0)) == body ? dest : p;
}
`,w=`
uniform highp sampler2D u_detailFlags;
int detailAt(highp sampler2D owners, ivec2 p) {
  ivec3 owner = ivec3(round(texelFetch(owners, p, 0).rgb * 255.0));
  int i = owner.r + owner.g * 256 + owner.b * 65536 - 1;
  if (i < 0) return 0;
  return 8 | int(texelFetch(u_detailFlags, ivec2((i >> 2) & 511, i >> 11), 0)[i & 3]);
}
bool protectedGap(highp sampler2D owners, sampler2D depths, ivec2 p) {
  ivec2 size = textureSize(depths, 0);
  float depth = texelFetch(depths, p, 0).r;
  for (int axis = 0; axis < 2; axis++) {
    ivec2 step = axis == 0 ? ivec2(1, 0) : ivec2(0, 1);
    ivec2 a = p - step, b = p + step;
    if (any(lessThan(a, ivec2(0))) || any(greaterThanEqual(b, size))) continue;
    float front = max(texelFetch(depths, a, 0).r, texelFetch(depths, b, 0).r);
    if (depth - front <= 0.004) continue;
    int group = detailAt(owners, a) >> 4;
    if (group != 0 && group == (detailAt(owners, b) >> 4)) return true;
  }
  return false;
}
`,k=`#version 300 es
void main(){ vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2); gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }`,T=`#version 300 es
precision highp float;
${n||f||u||v?"precision highp int;":""}
uniform sampler2D u_scene, u_depth, u_crispScene, u_crispDepth;
${c?Fr(d):""}
uniform bool u_paintOn;
${u?Ou+"uniform vec3 u_relightFog; uniform vec2 u_relightFogRange;":""}
uniform vec3 u_line;
uniform float u_edge;
// the tone look (a diorama's look.tone, or the Tone option: PixelLook's stipple): brightness below the cutoff is black, the rest
// mapped onto the stops (u_toneStops: colour, and its place in .a), each pixel between two stops taking one or the other by its rank
// in a fixed pattern (Bayer or blue noise) on the screen's art grid
uniform float u_toneOn, u_toneCut, u_toneAmt; uniform int u_toneN; uniform highp sampler2D u_toneStops;
${m?"uniform ivec2 u_toneThSize;":"uniform highp sampler2D u_toneTh;"}
uniform vec3 u_pal[${_r}], u_out[${_r}], u_outl[${_r}];   // (u_outl: what each colour is shown as where a carried light falls on it)
uniform int u_n;
uniform float u_grade; uniform float u_bars; uniform int u_remapLine;
uniform float u_dither, u_luma, u_bypass, u_colored, u_refract, u_ao, u_aor;
uniform float u_lines, u_lineGap, u_lineK, u_lineLit;
out vec4 o;
${t?ka(r,a,i)+A:""}
const float BAYER[16] = float[16](0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0, 3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0);
const ivec2 AOT[8] = ivec2[8](ivec2(2, 0), ivec2(-2, 0), ivec2(0, 2), ivec2(0, -2), ivec2(1, 1), ivec2(-1, 1), ivec2(1, -1), ivec2(-1, -1));
// light in the air behind a round stained window (a diorama's .glass): the window's centre and radius, the way its light travels, six glass
// colours, and the eye. Each pixel's line of sight is walked where it crosses the beam; every step adds the colour of the pane it lies behind,
// thinned or thickened by a haze that drifts, and the sum is added to the finished picture: this is light, so it is not held to the palette.
uniform mat4 u_gview; uniform vec3 u_geye, u_gd; uniform vec4 u_gw, u_gcam; uniform float u_gk, u_gtime, u_gortho; uniform vec3 u_gc[6];
// colour per pixel (a diorama's look.pixel): the solid dab in front at each pixel (u_idxTex), what it is coloured from (u_pixTex: its
// ramp, how lit, its pattern, the way its surface truly faces), its middle (u_data); the camera, to meet each pixel's line of sight
// with the dab's plane; the patterns and ramps. The pixel is coloured at that exact place, its light the mean of the pixels round
// it on the same ramp and surface, and a stone, tile or board's edge is drawn where the cell changes from this pixel to the next
uniform highp sampler2D u_idxTex, u_pixTex, u_dat; uniform float u_pixOn, u_tanF, u_asp, u_fpG, u_ol, u_olEps, u_olGap, u_ptime, u_portho, u_shape; uniform int u_olK; uniform mat4 u_pview; uniform vec3 u_peye;
uniform vec4 u_patK4[8], u_patP[128], u_rmp4[128], u_rmpN4[16]; uniform float u_detail;
int jm2(int v) { return v - 2 * int(trunc(float(v) * 0.5)); }   // (v % 2 as script does it, negative for a negative odd v)
int dabAt(ivec2 q) { ivec2 s = textureSize(u_idxTex, 0); if (q.x < 0 || q.y < 0 || q.x >= s.x || q.y >= s.y) return -1;
  vec4 e = texelFetch(u_idxTex, q, 0) * 255.0; return int(e.r + 0.5) + int(e.g + 0.5) * 256 + int(e.b + 0.5) * 65536 - 1; }
vec4 pixA(int i) { return texelFetch(u_pixTex, ivec2((i & 1023) * 2, i >> 10), 0); }
vec4 pixB(int i) { return texelFetch(u_pixTex, ivec2((i & 1023) * 2 + 1, i >> 10), 0); }
uint hsh(int i, int j, int k, int s) { uint h = uint(i) * 374761393u + uint(j) * 668265263u + uint(k) * 1440662683u + uint(s) * 1274126177u;
  h = (h ^ (h >> 13u)) * 1274126177u; h ^= h >> 16u; h *= 2246822519u; h ^= h >> 13u; return h; }
float hsf(int i, int j, int k, int s) { return float(hsh(i, j, k, s)) / 4294967296.0; }
int rlen(int r) { return int(u_rmpN4[r >> 2][r & 3] + 0.5) & 15; }
bool lineOff(int r) { return (int(u_rmpN4[r >> 2][r & 3] + 0.5) & 16) != 0; }
// two ramps of one material (its shade ramp and its lit one share colours where they meet): not an edge between things
bool sameStuff(int a, int b) { return a == b || (int(u_rmpN4[a >> 2][a & 3] + 0.5) >> 5) == (int(u_rmpN4[b >> 2][b & 3] + 0.5) >> 5); }
int rampAt(int r, int b) { int x = r * 8 + clamp(b, 0, rlen(r) - 1); return int(u_rmp4[x >> 2][x & 3] + 0.5); }
int bandOf(int r, float t) { return clamp(int(floor(t * float(rlen(r)))), 0, rlen(r) - 1); }
float lvl(float px0, float fp) { return fp > 0.0 ? px0 * exp2(floor(log2(fp / px0) + 0.5)) : px0; }
// where this pixel's line of sight meets the plane of dab i, and how big a screen pixel is there
vec4 hitOf(ivec2 q, int i, vec3 n) { ivec2 sz = textureSize(u_idxTex, 0);
  vec3 v = vec3(((float(q.x) + 0.5) / float(sz.x) * 2.0 - 1.0) * u_tanF * u_asp, ((float(q.y) + 0.5) / float(sz.y) * 2.0 - 1.0) * u_tanF, -1.0);
  // (orthographic: each line of sight starts at its own point on the picture's plane and all run straight ahead)
  vec3 o0 = u_portho > 0.5 ? u_peye + transpose(mat3(u_pview)) * vec3(v.xy, 0.0) : u_peye;
  vec3 d = transpose(mat3(u_pview)) * (u_portho > 0.5 ? vec3(0.0, 0.0, -1.0) : v); vec3 c = texelFetch(u_dat, ivec2((i & 511) << 2, i >> 9), 0).xyz;
  float den = dot(n, d), s = abs(den) > 1e-6 ? dot(n, c - o0) / den : 0.0;
  // (a pixel's size on the surface, for the pattern's level: the same over a whole face, from the camera's distance and the face's slant)
  float ce = abs(dot(n, vec3(u_pview[0][2], u_pview[1][2], u_pview[2][2])));
  return s > 0.0 ? vec4(o0 + d * s, u_fpG / max(0.3, ce)) : vec4(c, 0.0); }
// a pattern's cell where the pixel lands (the same over one stone, tile or board), and the colours of its body and edges
struct Cell { ivec3 key, sel; int body, below, above, left; };
ivec2 g_q;   // (the pixel being coloured, for patterns drawn as upright pixel pictures)
float g_fp;   // (and the size of a screen pixel on its surface)
/* points pinned to the world, nested over detail levels. Level L's cells (a size times 2^L) each show one point: the one its chosen
   child shows, and so down to the finest level (LMIN). So a point shown at one level is shown at every finer one, in the same place:
   zooming out takes points away one by one (between L and L + 1 the cells not chosen by their parent go, each at its own moment)
   and zooming in brings them back; none ever moves */
const int LMIN = -2;
bool shown2(ivec2 c, int L, float f, int sd) { ivec2 pa = ivec2(floor(vec2(c) * 0.5)); int ch = int(hsf(pa.x, pa.y, 21 + L, sd) * 4.0);
  return c - pa * 2 == ivec2(ch & 1, ch >> 1) || hsf(c.x, c.y, 41 + L, sd) >= f; }
ivec2 atom2(ivec2 c, int L, int sd) { for (int l = 0; l < 8; l++) { if (L - l <= LMIN) break; int ch = int(hsf(c.x, c.y, 20 + L - l, sd) * 4.0); c = c * 2 + ivec2(ch & 1, ch >> 1); } return c; }
bool shown3(ivec3 c, int L, float f, int sd) { ivec3 pa = ivec3(floor(vec3(c) * 0.5)); int ch = int(hsf(pa.x + 7 * pa.z, pa.y, 21 + L, sd) * 8.0);
  return c - pa * 2 == ivec3(ch & 1, (ch >> 1) & 1, ch >> 2) || hsf(c.x + 7 * c.z, c.y, 41 + L, sd) >= f; }
ivec3 atom3(ivec3 c, int L, int sd) { for (int l = 0; l < 8; l++) { if (L - l <= LMIN) break; int ch = int(hsf(c.x + 7 * c.z, c.y, 20 + L - l, sd) * 8.0); c = c * 2 + ivec3(ch & 1, (ch >> 1) & 1, ch >> 2); } return c; }
// (the level for a surface's pixel size: L and how far toward L + 1)
int nestL(float p, out float f) { float lam = clamp(log2(max(g_fp, 1e-6) / p), float(LMIN), 4.0); int L = int(floor(lam)); f = lam - float(L); return L; }
const int TUFTS[6] = int[6](17732, 4782, 324, 11118, 2700, 8524); const int LEAFM[4] = int[4](2274, 4812, 10692, 5312); const int CLUMPS[4] = int[4](42975166, 17211164, 38797084, 9150366); const int NEEDLES[4] = int[4](21956, 3268, 24964, 10368); const int CRACKS[4] = int[4](1100, 4289, 368, 192); const int RIPPLES[4] = int[4](14, 108, 7, 22);
vec3 unfoldN(vec2 q, vec3 dflt) { if (q.x > 8.0) return dflt; float y = 1.0 - abs(q.x) - abs(q.y); vec2 xz = q;
  if (y < 0.0) xz = (1.0 - abs(q.yx)) * vec2(q.x >= 0.0 ? 1.0 : -1.0, q.y >= 0.0 ? 1.0 : -1.0); return normalize(vec3(xz.x, y, xz.y)); }
Cell cellAtL(int k, int r, vec3 P, vec3 n, vec3 fn, float t, float p) {
  Cell C; C.key = ivec3(-99999); C.sel = ivec3(0); int b = bandOf(r, t); C.body = rampAt(r, b); C.below = C.body; C.above = C.body; C.left = C.body;
  int kind = int(u_patK4[k >> 2][k & 3] + 0.5); vec4 a = u_patP[k * 4], e = u_patP[k * 4 + 1]; int sd = int(e.x + 0.5);
  if (kind == 1) {   // stones in courses
    float sl = a.x * p, sh = a.y * p; vec3 uvf = abs(n.y) > 0.7 ? vec3(P.x, P.z, 0.0) : abs(n.x) > abs(n.z) ? vec3(P.z * sign(n.x == 0.0 ? 1.0 : n.x), P.y, 1.0) : vec3(-P.x * sign(n.z == 0.0 ? 1.0 : n.z), P.y, 2.0);
    int face = int(uvf.z), row = int(floor(uvf.y / sh)); float off = float(jm2(row)) * 0.5 * sl + hsf(row, face, 0, sd) * sl * 0.3;
    int slot = int(floor((uvf.x + off) / sl)); float su = uvf.x + off - float(slot) * sl;
    bool halfS = hsf(slot, row, face, sd + 9) > 0.86, keepS = hsf(slot, row, face, sd + 7) > 0.28; int col;
    if (halfS && su > sl * 0.5) col = slot * 2 + 1; else if (keepS) col = slot * 2;
    else { int s2 = slot - 1; col = s2 * 2; for (int g = 0; g < 4; g++) { if (hsf(s2, row, face, sd + 9) > 0.86) { col = s2 * 2 + 1; break; } if (hsf(s2, row, face, sd + 7) > 0.28 || g == 3) { col = s2 * 2; break; } s2--; } }
    float hv = hsf(col, row, face, sd + 3); int dd = hv < a.w * 0.6 ? -1 : hv > 1.0 - a.w * 0.4 ? 1 : 0; int n0 = rlen(r);
    C.body = rampAt(r, b + dd); C.below = rampAt(r, b - int(a.z + 0.5)); C.left = C.below; C.above = rampAt(r, b + dd + (b < n0 - 1 ? 1 : 0));
    C.key = ivec3(face, row, col);
  } else if (kind == 2) {   // boards
    float w = a.x * p; int ax = int(a.y + 0.5); float al = ax == 0 ? P.x : ax == 1 ? P.z : P.y;
    float cc = ax == 2 ? (abs(n.x) > abs(n.z) ? P.z : P.x) : abs(n.y) > 0.7 ? (ax == 0 ? P.z : P.x) : P.y;
    int k0 = int(floor(cc / w)); bool wide = hsf(k0, 9, 0, sd) < 0.3; int kk = wide && jm2(k0) != 0 ? k0 - 1 : k0;
    float len = (6.0 + 10.0 * hsf(kk, 0, 0, sd)) * p * 4.0, ee = al + hsf(kk, 1, 0, sd) * len; int seg = int(floor(ee / len));
    C.body = rampAt(r, b + (hsf(kk, seg, 4, sd) < 0.2 ? -1 : 0)); C.below = rampAt(r, b - 2); C.left = C.below; C.above = C.body;
    C.key = ivec3(kk, seg, 0);
  } else if (kind == 3) {   // tiles: the lower edge a lit lip, the upper edge in the row above's shadow, the sides seams
    float tw = a.x * p, th = a.y * p, u = abs(n.x) > abs(n.z) ? P.z : P.x; int row = int(floor(P.y / th));
    float off = float(jm2(row)) * 0.5 * tw; int col = int(floor((u + off) / tw));
    C.body = rampAt(r, b + (hsf(col, row, 0, sd) < 0.08 ? -1 : 0)); C.below = rampAt(r, b + 1); C.above = rampAt(r, b - 2);
    C.left = P.y - float(row) * th < th * 0.5 ? rampAt(r, b - 1) : C.body;   // (seams only on a tile's lower half: shingles, not a grid)
    C.key = ivec3(row, col, 1);
  } else if (kind == 6) {   // thatch: courses along the eaves, bundles shading them, ragged feet; a course is one cell
    float ch = a.x * p, bw = a.y * p, u = abs(n.x) > abs(n.z) ? P.z : P.x; int row = int(floor(P.y / ch)); float f = P.y - float(row) * ch;
    int cU = int(floor((u + hsf(row + 1, 0, 2, sd) * bw) / bw)); float sagU = floor(hsf(cU, row + 1, 1, sd) * (a.z + 0.999)) * p; int col;
    if (f >= ch - sagU) { row++; col = cU; } else col = int(floor((u + hsf(row, 0, 2, sd) * bw) / bw));
    float hv = hsf(col, row, 3, sd); int dd = hv < 0.28 ? -1 : hv > 0.82 ? 1 : 0;
    C.body = rampAt(r, b + dd); C.below = rampAt(r, b + 1); C.above = rampAt(r, b - 2); C.left = rampAt(r, b - 1);
    C.key = ivec3(row, 0, 6);
  } else if (kind == 5) {   // leaves: clusters round Worley points, each lit as a dome and as the crown's shape: scalloped band edges
    float cl = a.x * p; vec3 g = P / cl; ivec3 ig = ivec3(floor(g)); float best = 1e9; vec3 fq = vec3(0.0);
    for (int kz = -1; kz <= 1; kz++) for (int ky = -1; ky <= 1; ky++) for (int kx = -1; kx <= 1; kx++) { ivec3 c3 = ig + ivec3(kx, ky, kz);
      vec3 q = vec3(c3) + 0.15 + 0.7 * vec3(hsf(c3.x, c3.y, c3.z, sd), hsf(c3.x, c3.y, c3.z, sd + 1), hsf(c3.x, c3.y, c3.z, sd + 2)); vec3 dq = q - g; float d2 = dot(dq, dq);
      if (d2 < best) { best = d2; fq = q; } }
    vec3 L = e.yzw, dd = normalize(P - fq * cl), nc = normalize(fn * (1.0 - a.y) + dd * a.y);
    float t2 = t + a.z * (max(0.0, dot(nc, L)) - max(0.0, dot(fn, L))); int b2 = bandOf(r, t2), body = rampAt(r, b2);
    // leaf marks: little upright pixel pictures of leaves at points over the crown, darker in the light and lighter in the shade
    if (a.w > 0.0) { float fr; int L = nestL(p, fr); float mc = u_patP[k * 4 + 2].x * p * exp2(float(L)), mA = u_patP[k * 4 + 2].x * p * exp2(float(LMIN)); ivec3 mg = ivec3(floor(P / mc)); int best = -9, col = -1; ivec2 sz = textureSize(u_idxTex, 0); mat3 V = mat3(u_pview);
      for (int kz = -1; kz <= 1; kz++) for (int ky = -1; ky <= 1; ky++) for (int kx = -1; kx <= 1; kx++) { ivec3 cL = mg + ivec3(kx, ky, kz); if (!shown3(cL, L, fr, sd)) continue; ivec3 c3 = atom3(cL, L, sd);
        if (hsf(c3.x, c3.y, c3.z, sd + 5) > a.w) continue;
        vec3 Q = (vec3(c3) + 0.15 + 0.7 * vec3(hsf(c3.x, c3.y, c3.z, sd), hsf(c3.x, c3.y, c3.z, sd + 1), hsf(c3.x, c3.y, c3.z, sd + 2))) * mA;
        if (dot(Q - P, Q - P) > mc * mc * 1.5) continue;
        vec3 vs = V * (Q - u_peye); float iw = u_portho > 0.5 ? 1.0 : 1.0 / max(-vs.z, 1e-6);
        vec2 sc = vec2((vs.x * iw / (u_tanF * u_asp) + 1.0) * 0.5 * float(sz.x) - 0.5, (vs.y * iw / u_tanF + 1.0) * 0.5 * float(sz.y) - 0.5);
        int ox = int(floor(float(g_q.x) - sc.x + 0.5)), oy = int(floor(float(g_q.y) - sc.y + 0.5));
        if (abs(ox) > 2 || oy < 0 || oy > 2 || oy <= best) continue;
        int m = LEAFM[int(hsf(c3.x, c3.y, c3.z, sd + 6) * 4.0) % 4]; if (((m >> (oy * 5 + ox + 2)) & 1) == 0) continue;
        best = oy; col = rampAt(r, b2 + (float(b2) >= float(rlen(r)) * 0.5 ? -1 : 1)); }
      if (col >= 0) body = col; }
    C.body = body; C.below = body; C.above = body; C.left = body; C.key = ivec3(floor(fq));
  } else if (kind == 7) {   // turf: an even ground (darker in big patches) scattered with upright tufts, each a little pixel picture anchored to the ground
    float ps = a.z, pn = sin(P.x / ps + 1.3 * sin(P.z / (ps * 1.7))) * sin(P.z / ps + 0.9 * sin(P.x / (ps * 1.3)));
    float fr; int L = nestL(p, fr); float cl = a.x * p * exp2(float(L)), cA = a.x * p * exp2(float(LMIN));
    int bb = max(0, b - (pn > 0.55 ? 1 : 0) + int(floor(e.z + 0.5))), body = rampAt(r, bb); int ix = int(floor(P.x / cl)), iz = int(floor(P.z / cl));
    if (n.y >= 0.5) {
      int d = bb <= rlen(r) - 2 ? 1 : -1, best = -9, col = -1, nf = int(a.w + 0.5); bool shade = false; vec4 F0 = u_patP[k * 4 + 2], F1 = u_patP[k * 4 + 3];
      ivec2 sz = textureSize(u_idxTex, 0); mat3 V = mat3(u_pview);
      for (int kz = -1; kz <= 1; kz++) for (int kx = -1; kx <= 1; kx++) { ivec2 c2 = ivec2(ix + kx, iz + kz); if (!shown2(c2, L, fr, sd)) continue;
        ivec2 at2 = atom2(c2, L, sd); int ax = at2.x, cz = at2.y;
        if (hsf(ax, cz, 4, sd) > a.y) continue;
        vec2 qw = vec2((float(ax) + 0.15 + 0.7 * hsf(ax, cz, 0, sd)) * cA, (float(cz) + 0.15 + 0.7 * hsf(ax, cz, 1, sd)) * cA);
        vec3 vs = V * (vec3(qw.x, P.y, qw.y) - u_peye); float iw = u_portho > 0.5 ? 1.0 : 1.0 / max(-vs.z, 1e-6);
        vec2 sc = vec2((vs.x * iw / (u_tanF * u_asp) + 1.0) * 0.5 * float(sz.x) - 0.5, (vs.y * iw / u_tanF + 1.0) * 0.5 * float(sz.y) - 0.5);
        int oy = int(floor(float(g_q.y) - sc.y + 0.5));
        int lean = e.w > 0.5 && oy >= 2 && sin(u_ptime * 1.5 - (qw.x * 0.8 + qw.y * 0.6) * 3.0) > 0.5 ? 1 : 0;   // (gusts over the lawn: tops lean a pixel)
        int ox = int(floor(float(g_q.x) - sc.x + 0.5)) - lean;
        if (hsf(ax, cz, 8, sd) < e.y) {   // (a clump: bigger, a step lighter, its top two, a dark line under it)
          if (oy == -1 && abs(ox) <= 2) shade = true;
          if (abs(ox) > 3 || oy < 0 || oy > 3 || oy <= best) continue;
          int m = CLUMPS[int(hsf(ax, cz, 6, sd) * 4.0) % 4], bit = oy * 7 + ox + 3; if (((m >> bit) & 1) == 0) continue;
          best = oy; col = rampAt(r, bb + (d > 0 ? (oy == 3 || ((m >> (bit + 7)) & 1) == 0 ? 2 : 1) : d)); continue; }
        if (oy == -1 && abs(ox) <= 1) shade = true;
        if (abs(ox) > 2 || oy < 0 || oy > 2 || oy <= best) continue;
        float hf = hsf(ax, cz, 5, sd); int fl = -1; if (nf > 0 && hf < F0.y) fl = 0; else if (nf > 1 && hf < F0.y + F1.x) fl = 1;
        int m = fl >= 0 ? 4548 : TUFTS[int(hsf(ax, cz, 6, sd) * 6.0) % 6];
        if (((m >> (oy * 5 + ox + 2)) & 1) == 0) continue;
        best = oy;
        if (fl == 0) col = int((ox == 0 && oy == 1 ? F0.z : F0.x) + 0.5); else if (fl == 1) col = int((ox == 0 && oy == 1 ? F1.y : F0.w) + 0.5);
        else col = rampAt(r, bb + (oy == 2 && d > 0 ? 2 : d)); }
      if (col >= 0) body = col; else if (shade) body = rampAt(r, bb - 1);
    }
    C.body = body; C.below = body; C.above = body; C.left = body; C.sel = ivec3(0, 0, 7);
  } else if (kind == 9) {   // needles: a conifer's tier lit as its cone, needle marks a step lighter, dark under the tier above
    int body = C.body; float fr; int L = nestL(p, fr); float mc = a.z * p * exp2(float(L)), mA = a.z * p * exp2(float(LMIN)); ivec3 mg = ivec3(floor(P / mc)); int best = -9; ivec2 sz = textureSize(u_idxTex, 0); mat3 V = mat3(u_pview);
    for (int kz = -1; kz <= 1; kz++) for (int ky = -1; ky <= 1; ky++) for (int kx = -1; kx <= 1; kx++) { ivec3 cL = mg + ivec3(kx, ky, kz); if (!shown3(cL, L, fr, sd)) continue; ivec3 c3 = atom3(cL, L, sd);
      if (hsf(c3.x, c3.y, c3.z, sd + 5) > a.y) continue;
      vec3 Q = (vec3(c3) + 0.15 + 0.7 * vec3(hsf(c3.x, c3.y, c3.z, sd), hsf(c3.x, c3.y, c3.z, sd + 1), hsf(c3.x, c3.y, c3.z, sd + 2))) * mA;
      if (dot(Q - P, Q - P) > mc * mc * 1.5) continue;
      vec3 vs = V * (Q - u_peye); float iw = u_portho > 0.5 ? 1.0 : 1.0 / max(-vs.z, 1e-6);
      vec2 sc = vec2((vs.x * iw / (u_tanF * u_asp) + 1.0) * 0.5 * float(sz.x) - 0.5, (vs.y * iw / u_tanF + 1.0) * 0.5 * float(sz.y) - 0.5);
      int ox = int(floor(float(g_q.x) - sc.x + 0.5)), oy = int(floor(float(g_q.y) - sc.y + 0.5));
      if (abs(ox) > 2 || oy < 0 || oy > 2 || oy <= best) continue;
      int m = NEEDLES[int(hsf(c3.x, c3.y, c3.z, sd + 6) * 4.0) % 4]; if (((m >> (oy * 5 + ox + 2)) & 1) == 0) continue;
      best = oy; body = rampAt(r, b + (b >= rlen(r) - 1 ? -1 : 1)); }
    C.body = body; C.below = body; C.left = body; C.above = rampAt(r, b - 2); C.key = ivec3(int(a.x + 0.5), 0, 9);
  } else if (kind == 10) {   // rock: plain stone with upright marks of cracks (two steps darker) and now and then a pebble of light
    int body = C.body; float fr; int L = nestL(p, fr); float mc = a.x * p * exp2(float(L)), mA = a.x * p * exp2(float(LMIN)); ivec3 mg = ivec3(floor(P / mc)); int best = -9; ivec2 sz = textureSize(u_idxTex, 0); mat3 V = mat3(u_pview);
    for (int kz = -1; kz <= 1; kz++) for (int ky = -1; ky <= 1; ky++) for (int kx = -1; kx <= 1; kx++) { ivec3 cL = mg + ivec3(kx, ky, kz); if (!shown3(cL, L, fr, sd)) continue; ivec3 c3 = atom3(cL, L, sd);
      if (hsf(c3.x, c3.y, c3.z, sd + 5) > a.y) continue;
      vec3 Q = (vec3(c3) + 0.15 + 0.7 * vec3(hsf(c3.x, c3.y, c3.z, sd), hsf(c3.x, c3.y, c3.z, sd + 1), hsf(c3.x, c3.y, c3.z, sd + 2))) * mA;
      if (dot(Q - P, Q - P) > mc * mc * 1.5) continue;
      vec3 vs = V * (Q - u_peye); float iw = u_portho > 0.5 ? 1.0 : 1.0 / max(-vs.z, 1e-6);
      vec2 sc = vec2((vs.x * iw / (u_tanF * u_asp) + 1.0) * 0.5 * float(sz.x) - 0.5, (vs.y * iw / u_tanF + 1.0) * 0.5 * float(sz.y) - 0.5);
      int ox = int(floor(float(g_q.x) - sc.x + 0.5)), oy = int(floor(float(g_q.y) - sc.y + 0.5));
      if (abs(ox) > 2 || oy < 0 || oy > 2 || oy <= best) continue;
      int mi = int(hsf(c3.x, c3.y, c3.z, sd + 6) * 4.0) % 4; if (((CRACKS[mi] >> (oy * 5 + ox + 2)) & 1) == 0) continue;
      best = oy; body = rampAt(r, b + (mi == 3 ? 1 : -2)); }
    C.body = body; C.below = body; C.above = body; C.left = body;
  } else if (kind == 8) {   // water: its own colour as it was made (shallows, foam), with ripples twinkling on it
    float fr; int L = nestL(p, fr); float cl = a.x * p * exp2(float(L)), cA = a.x * p * exp2(float(LMIN));
    C.body = -2; int ix = int(floor(P.x / cl)), iz = int(floor(P.z / cl)); C.sel = ivec3(0, 0, 8);
    ivec2 sz = textureSize(u_idxTex, 0); mat3 V = mat3(u_pview);
    for (int kz = -1; kz <= 1; kz++) for (int kx = -1; kx <= 1; kx++) { ivec2 c2 = ivec2(ix + kx, iz + kz); if (!shown2(c2, L, fr, sd)) continue;
      ivec2 at2 = atom2(c2, L, sd); int ax = at2.x, cz = at2.y;
      if (hsf(ax, cz, 4, sd) > a.y) continue; float ph = u_ptime * a.z + hsf(ax, cz, 7, sd); if (fract(ph) > 0.6) continue;
      vec3 vs = V * (vec3((float(ax) + 0.15 + 0.7 * hsf(ax, cz, 0, sd)) * cA, P.y, (float(cz) + 0.15 + 0.7 * hsf(ax, cz, 1, sd)) * cA) - u_peye); float iw = u_portho > 0.5 ? 1.0 : 1.0 / max(-vs.z, 1e-6);
      vec2 sc = vec2((vs.x * iw / (u_tanF * u_asp) + 1.0) * 0.5 * float(sz.x) - 0.5, (vs.y * iw / u_tanF + 1.0) * 0.5 * float(sz.y) - 0.5);
      int ox = int(floor(float(g_q.x) - sc.x + 0.5)), oy = int(floor(float(g_q.y) - sc.y + 0.5)), m = RIPPLES[int(hsf(ax, cz, 6, sd) * 4.0) % 4];
      if (abs(ox) <= 2 && oy >= 0 && oy <= 1 && ((m >> (oy * 5 + ox + 2)) & 1) != 0) { C.body = rampAt(r, b + 2); break; } }
    C.below = C.body; C.above = C.body; C.left = C.body;
  } else if (kind == 4) {   // grass: darker patches, tufts, flowers
    float ps = a.z, pn = sin(P.x / ps + 1.3 * sin(P.z / (ps * 1.7))) * sin(P.z / ps + 0.9 * sin(P.x / (ps * 1.3)));
    int bb = pn > 0.55 ? max(0, b - 1) : b; float cl = a.y * p; int ii = int(floor(P.x / cl)), kz = int(floor(P.z / cl));
    float h = hsf(ii, kz, 0, sd), cx = (float(ii) + 0.25 + 0.5 * hsf(ii, kz, 1, sd)) * cl, cz = (float(kz) + 0.25 + 0.5 * hsf(ii, kz, 2, sd)) * cl;
    float dx = (P.x - cx) / p, dz = (P.z - cz) / p, f = 0.0; int body = rampAt(r, bb); int nf = int(a.w + 0.5);
    vec4 F0 = u_patP[k * 4 + 1], F1 = u_patP[k * 4 + 2], F2 = u_patP[k * 4 + 3];
    float fc[3] = float[3](F0.y, F1.x, F1.w), fs[3] = float[3](F0.z, F1.y, F2.x), fm[3] = float[3](F0.w, F1.z, F2.y);
    bool done = false;
    for (int q = 0; q < 3; q++) { if (q >= nf || done) break; f += fs[q];
      if (h < f) { done = true; if (abs(dx) + abs(dz) < 1.1) body = int((abs(dx) < 0.5 && abs(dz) < 0.5 ? fm[q] : fc[q]) + 0.5); } }
    if (!done && h < f + a.x && abs(dz) < 0.6 && abs(dx) < 1.6) body = rampAt(r, bb + (bb >= rlen(r) - 2 ? -1 : 1));
    C.body = body; C.below = body; C.above = body; C.left = body; C.sel = ivec3(ii, kz, 4);
  }
  if (kind != 4 && kind != 7 && kind != 8) C.sel = C.key;
  return C; }
/* a pattern's detail, pinned to the world: stones, boards, tiles and thatch keep their real size at every zoom. Seen from far, where
   a screen pixel is bigger than the pattern's own, their seams go one by one: each cell joins its neighbour (along the course first,
   then course to course), each pair at its own moment as the camera draws back, so the stones merge and nothing moves; coming back in,
   the seams come back where they were. Points drawn as little pictures (tufts, marks, cracks, ripples) are pinned the same way,
   in nested sets (shown2/shown3). g_fp carries the size of a screen pixel on the surface to them */
ivec3 mergeKey(int kind, ivec3 k, int m) { if (m <= 0) return k;
  if (kind == 1) return ivec3(k.x, k.y >> max(0, m - 1), k.z >> (m + 1));   // stones: along the course first, then courses
  if (kind == 2) return ivec3(k.x >> max(0, m - 1), k.y >> m, k.z);          // boards: their ends first, then board to board
  if (kind == 3) return ivec3(k.x >> max(0, m - 1), k.y >> m, k.z);          // tiles: along the row, then rows
  if (kind == 6) return ivec3(k.x >> m, k.y, k.z);                           // thatch: course to course
  return k; }
Cell cellOf(int k, int r, vec3 P, vec3 n, vec3 fn, float t, float fp0) {
  /* (the level of detail is one for the whole picture, from the camera's distance alone: taken from each surface's slant it would
     differ from pixel to pixel, and change as the view turns, and the details would flicker) */
  float px0 = 1.0 / u_detail, fp = u_fpG; g_fp = fp;
  Cell C = cellAtL(k, r, P, n, fn, t, px0);
  if (C.key.x != -99999 && fp > px0) { int kind = int(u_patK4[k >> 2][k & 3] + 0.5); float lam = min(log2(fp / px0), 3.99); int m = int(floor(lam));
    ivec3 kn = mergeKey(kind, C.key, m + 1); C.key = hsf(kn.x, kn.y, kn.z, 4099) < lam - float(m) ? kn : mergeKey(kind, C.key, m); }
  return C; }
/* (smoothness: the cell of every pixel is worked out once, in a pass of its own (KEY_FS), and read here for the pixels round
   each one, instead of being worked out again for each of them) */
uniform highp isampler2D u_keyTex; uniform float u_keyOn;
ivec3 keyCalc(ivec2 q);
ivec3 keyAt(ivec2 q) { if (u_keyOn > 0.5) { ivec2 s = textureSize(u_keyTex, 0); if (q.x < 0 || q.y < 0 || q.x >= s.x || q.y >= s.y) return ivec3(-99999);
    ivec4 k = texelFetch(u_keyTex, q, 0); return k.w == 1 ? k.xyz : ivec3(-99999); } return keyCalc(q); }
ivec3 keyCalc(ivec2 q) { g_q = q; int i = dabAt(q); if (i < 0) return ivec3(-99999); if ((int(texelFetch(u_dat,ivec2(((i & 511)<<2)+2,i>>9),0).w) & 32768) != 0) return ivec3(-99999); vec4 A = pixA(i); if (A.x < 0.5 || A.z < 0.5) return ivec3(-99999);
  vec4 Bq = pixB(i); vec3 n = vec3(A.w, Bq.x, Bq.y); vec4 h = hitOf(q, i, n); return cellOf(int(A.z + 0.5) - 1, int(A.x + 0.5) - 1, h.xyz, n, unfoldN(Bq.zw, n), 0.5, h.w).key; }
bool differs(ivec3 k, ivec3 q) { return q.x != -99999 && q != k; }
const ivec2 N4o[4] = ivec2[4](ivec2(-1, 0), ivec2(1, 0), ivec2(0, -1), ivec2(0, 1)); bool g_pixed = false;
/* edge sprites (K.pixel.edge, an option): drawn first in a pass of their own (SPR_VS / SPR_FS: each stands on a point pinned to its
   surface), into u_sprLayer: which cell (8 + steps from the edge's own colour, or 100 + a palette colour), ramp and band */
uniform highp sampler2D u_sprLayer; uniform float u_sprOn, u_markA; bool g_spr = false;
${f?`uniform highp sampler2D u_materialStyles;
${V0}
float materialLight(float t, int id, int rampSize, ivec2 p) {
  int code = int(texelFetch(u_materialStyles, ivec2(id & 511, id >> 9), 0).y);
  int mode = code & 7, steps = (code >> 3) & 127;
  if (mode == 0 && steps == 0) return t;
  int bands = min(steps == 0 ? rampSize : steps, rampSize) - 1;
  if (bands < 1) return t;
  float level = clamp(t, 0.0, 1.0) * float(bands);
  return (mode == 0 ? floor(level + 0.5) :
    floor(level) + float(fract(level) > pixelStyleThreshold(mode, p))) / float(bands);
}
`:""}
${p?p.indexedGLSL:""}
vec3 pixColour(ivec2 p, vec3 c) {
  int i = dabAt(p); if (i < 0) return c;
  if ((int(texelFetch(u_dat,ivec2(((i & 511)<<2)+2,i>>9),0).w) & 32768) != 0) return c; vec4 A = pixA(i); if (A.x < 0.5) return c;
  // (only where the dab is what shows: nothing soft in front of it, no light carried onto it)
  vec4 t1 = texelFetch(u_dat, ivec2(((i & 511) << 2) + 1, i >> 9), 0); float pk = t1.w;
  vec3 baked = vec3(mod(pk, 256.0), mod(floor(pk / 256.0), 256.0), floor(pk / 65536.0)) / 255.0;
${u?`
  vec4 gain = relightAt(i);
  float fogAmount = 0.0;
  if (gain.w > 0.0) {
    if (u_relightFogRange.x < 1.0 && u_relightFogRange.y > 0.0)
      fogAmount = smoothstep(u_relightFogRange.x, 1.0, texelFetch(u_depth, p, 0).r) * u_relightFogRange.y;
    baked = mix(min(vec3(1.0), baked * gain.rgb), u_relightFog, fogAmount);
  }`:""}
${t||c?`
  vec3 center = texelFetch(u_dat, ivec2((i & 511) << 2, i >> 9), 0).xyz;
  float axial = ${t?"-(u_waterView * vec4(center, 1.0)).z":"dot(u_envEye-center,u_envBack)"};
  vec2 size = vec2(textureSize(u_scene, 0));`:""}
${t?`  vec3 mark;
  baked = waterPaint(baked, vec2(p) + 0.5, size, axial, mark);`:""}
${c?"  baked = envMedia(baked, vec2(p) + 0.5, size, axial);":""}
  if (max(abs(baked.r - c.r), max(abs(baked.g - c.g), abs(baked.b - c.b))) > 0.03) return c;
  int r = int(A.x + 0.5) - 1; float dc = texelFetch(u_depth, p, 0).r, sum = 0.0, cnt = 0.0;
  vec4 Bq = pixB(i); vec3 n = vec3(A.w, Bq.x, Bq.y);
  /* the light, smoothed over the same surface round the pixel (the same ramp, near in depth): over three by three; with the light
     shaper (an option), over seven by seven and only where the surface faces much the same way, so the light and the shade fall in a
     few big shapes with smooth edges, not wherever the light of each dab happens to cross a step */
  // (near the edge of a surface the big window is cut in half, and its mean would pull a lit rim toward the middle, shading that
  // follows the outline: there the three by three is kept, and the two are blended by how much of the big window is surface)
  bool shp = u_shape > 0.5; float s7 = 0.0, c7 = 0.0;
  for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) { bool small = abs(dx) <= 1 && abs(dy) <= 1, wide = shp && ((dx + dy) & 1) == 0; if (!small && !wide) continue;
    ivec2 q = p + ivec2(dx, dy); int j = dabAt(q); if (j < 0) continue; vec4 Aj = pixA(j);
    if (abs(Aj.x - A.x) > 0.5 || abs(texelFetch(u_depth, q, 0).r - dc) > 0.03) continue;
    if (small) { sum += Aj.y; cnt += 1.0; }
    if (wide) { vec4 Bj = pixB(j); if (dot(n, vec3(Aj.w, Bj.x, Bj.y)) >= 0.8) { s7 += Aj.y; c7 += 1.0; } } }
  float t = cnt > 0.0 ? sum / cnt : A.y;
  if (shp && c7 > 0.0) t = mix(t, s7 / c7, smoothstep(0.5, 0.85, c7 / 25.0));
  ${f?"t = materialLight(t, i, rlen(r), p);":""}
  int ci;
  if (A.z < 0.5) ci = rampAt(r, bandOf(r, t));
  else { vec4 h = hitOf(p, i, n); g_q = p; Cell C = cellOf(int(A.z + 0.5) - 1, r, h.xyz, n, unfoldN(Bq.zw, n), t, h.w); ci = C.body;
    if (C.key.x != -99999) { if (differs(C.key, keyAt(p - ivec2(0, 1)))) ci = C.below; else if (differs(C.key, keyAt(p - ivec2(1, 0)))) ci = C.left; else if (differs(C.key, keyAt(p + ivec2(0, 1)))) ci = C.above; } }
  if (ci == -2) return c;   // (a pattern that keeps the colour the dab was made with, here and there drawn over)
  /* outlines (look.outline): at the edge of a thing, where it meets another material, the background or something well behind it,
     the nearer pixel takes a darker step of its own ramp, so each thing is ringed in its own darker colour (a lit one more softly) */
  if (u_ol > 0.5 && !lineOff(r) && dc > -0.5) { bool edge = false, sky = false;
    ivec2 omx = textureSize(u_depth, 0) - 1;
    for (int k = 0; k < 4; k++) { ivec2 q = p + N4o[k]; if (texelFetch(u_depth, q, 0).r < -0.5) continue; float dd = texelFetch(u_depth, q, 0).r - dc; if (dd <= u_olEps) continue;
      // (a break must carry on past the next pixel or two: a hole in a surface, where what lies under it shows through, is not an edge)
      if (texelFetch(u_depth, clamp(p + 2 * N4o[k], ivec2(0), omx), 0).r - dc <= u_olEps || texelFetch(u_depth, clamp(p + 3 * N4o[k], ivec2(0), omx), 0).r - dc <= u_olEps) continue;
      int j = dabAt(q); if (j < 0 || dd > u_olGap) { edge = true; sky = sky || texelFetch(u_depth, q, 0).r >= 0.995; break; } vec4 Aj = pixA(j); if (!sameStuff(int(Aj.x + 0.5) - 1, r)) { edge = true; break; } }
    // (and a crease: where its own surface turns sharply, the lit side a step lighter, the other a step darker; not in leaves or grass)
    int ck = 0; bool soft = false; if (A.z > 0.5) { int kk = int(A.z + 0.5) - 1; int kd = int(u_patK4[kk >> 2][kk & 3] + 0.5); soft = kd == 5 || kd == 7; }
    if (!edge && !soft) for (int k = 0; k < 4; k++) { ivec2 q = p + N4o[k]; int j = dabAt(q); if (j < 0) continue; vec4 Aj = pixA(j);
      if (abs(Aj.x - A.x) > 0.5 || abs(texelFetch(u_depth, q, 0).r - dc) > u_olGap) continue; vec4 Bj = pixB(j);
      if (dot(n, vec3(Aj.w, Bj.x, Bj.y)) > 0.7) continue; ck = A.y >= Aj.y ? 1 : -1; break; }
    if (edge || ck != 0) { int bb = -1; for (int k = 0; k < 8; k++) { if (k >= rlen(r)) break; if (rampAt(r, k) == ci) { bb = k; break; } }
      // (a rim in the light takes a softer line than one in shade, or none against another thing: so the outline does not darken a
      // shape all round, whichever way it faces, which is pillow shading)
      int kk2 = bb * 2 >= rlen(r) ? (sky ? 1 : 0) : u_olK;
      if (bb >= 0) ci = rampAt(r, edge ? max(0, bb - kk2) : bb + ck); } }
  g_pixed = true;
  vec3 surfaceColor = u_pal[clamp(ci, 0, u_n - 1)];
  ${p?`vec2 facingSize = vec2(textureSize(u_idxTex, 0));
  surfaceColor = facingIndexed(surfaceColor, i, u_dat, u_ptime, u_pview, vec2(p) + 0.5,
    facingSize, facingSize.y / (2.0 * u_tanF), u_portho > 0.5);`:""}
  ${u?"if (gain.w > 0.0) surfaceColor = mix(min(vec3(1.0), surfaceColor * gain.rgb), u_relightFog, fogAmount);":""}
  ${t?"surfaceColor = waterPaint(surfaceColor,vec2(p)+0.5,size,axial,mark);":""}
  ${c?"surfaceColor = envMedia(surfaceColor,vec2(p)+0.5,size,axial);":""}
  return surfaceColor; }
const int GPET[12] = int[12](0, 3, 1, 4, 0, 3, 2, 4, 0, 3, 1, 4); const int GOUT[6] = int[6](3, 1, 4, 2, 0, 1);
vec3 glassPane(vec2 q) {
  float r = length(q) / u_gw.w * 2.6, a = fract(atan(q.y, q.x) / 6.2831853 + 1.0);
  if (r > 2.52) return vec3(0.0); if (r < 0.5) return u_gc[5]; if (r < 0.64) return vec3(0.0);
  if (r < 1.72) { float s = a * 12.0, k = floor(s), f = s - k, w = 0.07 / r; if (f < w || f > 1.0 - w) return vec3(0.0); if (r > 1.2 && abs(f - 0.5) > 0.5 - (r - 1.2) * 0.75) return vec3(0.0); return r < 0.98 ? u_gc[5] : u_gc[GPET[int(k) % 12]]; }
  if (r < 1.86) return vec3(0.0); float s = a * 24.0 + 0.5, k = floor(s), f = s - k; if (f < 0.07 || f > 0.93) return vec3(0.0);
  return length(vec2((f - 0.5) * 0.6, (r - 2.19) * 1.25)) < 0.36 ? u_gc[GOUT[int(k) % 6]] : vec3(0.0);
}
float glassHash(vec3 p) { return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453); }
float glassHaze(vec3 p) { vec3 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(mix(glassHash(i), glassHash(i + vec3(1.0, 0.0, 0.0)), f.x), mix(glassHash(i + vec3(0.0, 1.0, 0.0)), glassHash(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),
             mix(mix(glassHash(i + vec3(0.0, 0.0, 1.0)), glassHash(i + vec3(1.0, 0.0, 1.0)), f.x), mix(glassHash(i + vec3(0.0, 1.0, 1.0)), glassHash(i + vec3(1.0, 1.0, 1.0)), f.x), f.y), f.z); }
// sunlight through gaps in a canopy (a diorama's .glass with mode 'gaps', from K.dapple): each gap lets down a shaft along the light. A line
// of sight lights up by how much of a shaft it passes through, but only until it is well inside: a shaft is a flat, even band of light.
// Four looks along the part it passes through say how strong the band is there: it eases in just under its gap, thins as it goes down,
// is thicker where the haze drifts, and fades out toward the ground and toward the edge of the stand (the diorama's .glass at and r), so
// a shaft never ends on a hard line whatever it is seen from. With steps, the light is banded into that many levels, dithered only where
// one level gives way to the next, so a shaft is drawn as flat pixel tones are, with a stippled edge
uniform float u_gm, u_gq, u_gfl; uniform vec4 u_gh[24]; uniform int u_ghn;
vec3 glassGaps(vec3 c, ivec2 p, float dn, vec2 res) {
  vec2 ndc = (vec2(p) + 0.5) / res * 2.0 - 1.0; vec3 rv = u_gortho > 0.5 ? vec3(0.0, 0.0, -1.0) : normalize(vec3(ndc.x * u_gcam.x, ndc.y * u_gcam.y, -1.0)), dir = transpose(mat3(u_gview)) * rv;
  vec3 ge = u_gortho > 0.5 ? u_geye + transpose(mat3(u_gview)) * vec3(ndc.x * u_gcam.x, ndc.y * u_gcam.y, 0.0) : u_geye;   // (orthographic: parallel lines of sight)
  // (where nothing is drawn the line of sight goes on through the air: it is not stopped at the far side of the stand)
  float tmax = dn >= 0.999 ? 1e4 : (u_gcam.z + min(dn, 1.0) * (u_gcam.w - u_gcam.z)) / max(-rv.z, 0.05), sw = 0.0; vec3 sc = vec3(0.0);
  for (int i = 0; i < 24; i++) { if (i >= u_ghn) break;
    vec4 h = u_gh[i]; vec3 hc = h.xyz + vec3(sin(u_gtime * 0.7 + float(i) * 1.7), 0.0, cos(u_gtime * 0.6 + float(i) * 2.3)) * 0.05 * h.w;
    vec3 oc = ge - hc; float dd = dot(dir, u_gd), od = dot(oc, u_gd), A = 1.0 - dd * dd, Bq = dot(oc, dir) - od * dd, C = dot(oc, oc) - od * od - h.w * h.w, disc = Bq * Bq - A * C;
    if (A < 1e-5 || disc <= 0.0) continue;
    float sq = sqrt(disc), t0 = max((-Bq - sq) / A, 0.0), t1 = min((-Bq + sq) / A, tmax), lo = u_gfl - 0.6;
    if (abs(dir.y) > 1e-5) { float ty = (hc.y - ge.y) / dir.y, tf = (lo - ge.y) / dir.y; if (dir.y < 0.0) { t0 = max(t0, ty); t1 = min(t1, tf); } else { t0 = max(t0, tf); t1 = min(t1, ty); } }
    else if (ge.y > hc.y || ge.y < lo) continue;
    if (t1 <= t0) continue;
    float f = 0.0;
    for (int k = 0; k < 4; k++) { vec3 Q = ge + dir * mix(t0, t1, (float(k) + 0.5) / 4.0); float s = (hc.y - Q.y) / max(-u_gd.y, 0.05);
      f += smoothstep(0.0, 0.9, s) * smoothstep(lo, u_gfl + 0.6, Q.y) * (1.0 - smoothstep(u_gw.w * 0.72, u_gw.w, length(Q.xz - u_gw.xz))) * exp(-s * 0.09)
         * (0.8 + 0.45 * glassHaze(Q * 0.6 + vec3(u_gtime * 0.11, -u_gtime * 0.05, u_gtime * 0.07))); }
    float w = min(1.0, (t1 - t0) / (0.6 * h.w)) * f * 0.25 * (0.88 + 0.12 * sin(u_gtime * 1.3 + float(i) * 2.1));
    sc += u_gc[i - (i / 6) * 6] * w; sw += w; }
  if (sw <= 0.0) return c;
  vec3 col = sc / sw; float a = min(sw, 1.6);
  if (u_gq > 0.0) { float th = (BAYER[(p.x & 3) + ((p.y & 3) << 2)] + 0.5) / 16.0 - 0.5; a = floor(a * u_gq + 0.5 + th * 0.5) / u_gq; }   // (stippled only near a level's edge)
  return c + col * a * u_gk;
}
vec3 glassAir(vec3 c, ivec2 p, float dn, vec2 res) {
  if (u_gk <= 0.0) return c;
  if (u_gm > 0.5) return glassGaps(c, p, dn, res);
  vec2 ndc = (vec2(p) + 0.5) / res * 2.0 - 1.0; vec3 rv = u_gortho > 0.5 ? vec3(0.0, 0.0, -1.0) : normalize(vec3(ndc.x * u_gcam.x, ndc.y * u_gcam.y, -1.0)), dir = transpose(mat3(u_gview)) * rv;
  vec3 ge = u_gortho > 0.5 ? u_geye + transpose(mat3(u_gview)) * vec3(ndc.x * u_gcam.x, ndc.y * u_gcam.y, 0.0) : u_geye;   // (orthographic: parallel lines of sight)
  float tmax = (u_gcam.z + min(dn, 1.0) * (u_gcam.w - u_gcam.z)) / max(-rv.z, 0.05);
  vec3 oc = ge - u_gw.xyz; float dd = dot(dir, u_gd), od = dot(oc, u_gd), A = 1.0 - dd * dd, Bq = dot(oc, dir) - od * dd, C = dot(oc, oc) - od * od - u_gw.w * u_gw.w, disc = Bq * Bq - A * C;
  if (A < 1e-5 || disc <= 0.0) return c;
  float sq = sqrt(disc), t0 = max((-Bq - sq) / A, 0.0), t1 = min((-Bq + sq) / A, tmax), tm = -Bq / A, tw = 0.3 * sq / A; if (t1 <= t0) return c;
  // (the middle of the beam counts for most: what is seen is mainly the row of panes straight through its axis, drawn out along the light, so the
  // shafts keep their own colours side by side; the rest of the depth adds a little of everything, which is the haze)
  float jit = fract(52.9829189 * fract(dot(vec2(p), vec2(0.06711056, 0.00583715)))), dt = (t1 - t0) / 32.0, T = 1.0; vec3 sc = vec3(0.0);
  for (int i = 0; i < 32; i++) { vec3 P = ge + dir * (t0 + (float(i) + jit) * dt); float s = (P.z - u_gw.z) / u_gd.z; if (s < 0.05 || P.y < -0.05) continue;
    float dens = (0.45 + 1.0 * glassHaze(P * 0.5 + vec3(u_gtime * 0.07, -u_gtime * 0.04, u_gtime * 0.05))) * exp(-s * 0.02);
    float tt = (t0 + (float(i) + jit) * dt - tm) / tw; sc += T * glassPane(P.xy - u_gd.xy * s - u_gw.xy) * dens * dt * (0.22 + 1.9 * exp(-tt * tt)); T *= exp(-dens * dt * 0.03); }
  float lum = dot(sc, vec3(0.3, 0.55, 0.15)); sc = max(vec3(0.0), mix(vec3(lum), sc, 1.45));
  return c * mix(1.0, T, 0.7) + sc * u_gk;
}
// with coloured contours on, the inside of things comes from the picture drawn at its own size: glass bends that picture and contact shade
// darkens it here, exactly as they do in the plain look below
#define PIXEL_NATIVE
vec3 pixelNative(ivec2 p) {
  ivec2 mx = textureSize(u_crispDepth, 0) - 1; vec3 c = texelFetch(u_crispScene, p, 0).rgb; vec4 dm = texelFetch(u_crispDepth, p, 0);
  vec2 gg = vec2(texelFetch(u_crispDepth, clamp(p + ivec2(1, 0), ivec2(0), mx), 0).g - texelFetch(u_crispDepth, clamp(p - ivec2(1, 0), ivec2(0), mx), 0).g, texelFetch(u_crispDepth, clamp(p + ivec2(0, 1), ivec2(0), mx), 0).g - texelFetch(u_crispDepth, clamp(p - ivec2(0, 1), ivec2(0), mx), 0).g);
  if (dm.g + abs(gg.x) + abs(gg.y) > 0.0) c = texelFetch(u_crispScene, clamp(p + ivec2(round(gg * u_refract)), ivec2(0), mx), 0).rgb;
  if (u_ao > 0.0) { float occ = 0.0; for (int i = 0; i < 8; i++) { float dd = (dm.r - texelFetch(u_crispDepth, clamp(p + AOT[i], ivec2(0), mx), 0).r) / u_aor; if (dd > 0.08 && dd < 3.0) occ += min(1.0, dd); } c *= 1.0 - u_ao * min(1.0, occ / 4.0); }
  return c;
}
${l?`
uniform highp sampler2D u_glassBoundary, u_glassBack, u_glassThrough;
uniform vec2 u_glassRange;
uniform mat4 u_glassProjection;
float glassDepth(vec4 info) {
  return dot(floor(info.rgb*255.0+0.5),vec3(1.0,256.0,65536.0)) / 16777215.0;
}
vec3 refractContributions(ivec2 p, vec3 color) {
  vec4 front=texelFetch(u_glassBoundary,p,0);
  if (front.a==0.0) return color;
  float through=texelFetch(u_glassThrough,p,0).r;
  if (through<=0.0 || texelFetch(u_depth,p,0).g==0.0) return color;
  ivec2 mx=textureSize(u_depth,0)-1;
  vec2 delta=vec2(texelFetch(u_depth,clamp(p+ivec2(1,0),ivec2(0),mx),0).g-texelFetch(u_depth,clamp(p-ivec2(1,0),ivec2(0),mx),0).g,
    texelFetch(u_depth,clamp(p+ivec2(0,1),ivec2(0),mx),0).g-texelFetch(u_depth,clamp(p-ivec2(0,1),ivec2(0),mx),0).g);
  ivec2 source=clamp(p+ivec2(round(delta*u_refract)),ivec2(0),mx);
  if (all(equal(source,p))) return color;
  bool rear=texelFetch(u_glassBoundary,source,0).a>0.0;
  if (!rear) {
    float axial=mix(u_glassRange.x,u_glassRange.y,texelFetch(u_depth,source,0).r);
    vec4 clip=u_glassProjection*vec4(0.0,0.0,-axial,1.0);
    if (clip.z/clip.w*0.5+0.5 < glassDepth(front)) return color;
  }
  vec3 shifted=rear?texelFetch(u_glassBack,source,0).rgb:texelFetch(u_scene,source,0).rgb;
  return clamp(color + (shifted-texelFetch(u_glassBack,p,0).rgb)*through,0.0,1.0);
}`:""}
${e.glsl}
${x?a0:""}
${n?Ex(s,x):""}
${v?w:""}
// a hole a pixel across in a surface (its dabs, seen nearly edge on, leave gaps, and what lies under it or far behind shows through, as
// dark broken lines across the ground): it is drawn as the nearer of the pixels either side of it, which lie on the surface
ivec2 holeFill(ivec2 p) { ivec2 ms = textureSize(u_depth, 0) - 1; float d0 = texelFetch(u_depth, p, 0).r;
  ${v?"if (protectedGap(u_idxTex, u_depth, p)) return p;":""}
  // (colour per pixel knows which dab is in front at each pixel: a pixel with none, between two that have one, is a hole whatever the
  // depths say: dabs left out of outlines write none)
  if (${b?"u_pixOn > 0.5":"false"} && dabAt(p) < 0) for (int ax = 0; ax < 2; ax++) { ivec2 o = ax == 0 ? ivec2(0, 1) : ivec2(1, 0); if (dabAt(p + o) >= 0 && dabAt(p - o) >= 0) return p + o; }
  for (int ax = 0; ax < 2; ax++) { ivec2 o = ax == 0 ? ivec2(0, 1) : ivec2(1, 0), qa = clamp(p + o, ivec2(0), ms), qb = clamp(p - o, ivec2(0), ms);
    float da = texelFetch(u_depth, qa, 0).r, db = texelFetch(u_depth, qb, 0).r, gap = d0 - max(da, db);
    if (min(d0, min(da, db)) > -0.5 && gap > 0.004 && abs(da - db) < 0.6 * gap) return da < db ? qa : qb; }
  return p; }
vec3 toneAt(vec3 c, ivec2 p) {
    float lu = dot(c, vec3(0.30, 0.55, 0.15)); if (lu <= u_toneCut) return vec3(0.0);
    float v = (lu - u_toneCut) / (1.0 - u_toneCut); int lo = 0; for (int i = 0; i < 46; i++) { if (lo >= u_toneN - 2 || v <= texelFetch(u_toneStops, ivec2(lo + 1, 0), 0).a) break; lo++; }
    vec4 s0 = texelFetch(u_toneStops, ivec2(lo, 0), 0), s1 = texelFetch(u_toneStops, ivec2(lo + 1, 0), 0); ivec2 th = ${m?"u_toneThSize":"textureSize(u_toneTh, 0)"}, sz = textureSize(u_depth, 0);
    ivec2 screen=ivec2(p.x,sz.y-1-p.y);
    ivec2 rankAt=${x?"positiveGrid(markCoordinates(p,screen),th)":"screen%th"};
    float share = (v - s0.a) / max(1e-5, s1.a - s0.a),
      rank = ${m?"texelFetch(u_toneStops, rankAt + ivec2(0, 1), 0).r":"texelFetch(u_toneTh, rankAt, 0).r"};
    return share >= 0.5 + (rank - 0.5) * u_toneAmt ? s1.rgb : s0.rgb; }
// the finished colour of one pixel of the picture, in whichever look is on
vec3 plainAt(ivec2 p) {
  ivec2 artPixel = p;
  p = holeFill(p);
  vec3 c = texelFetch(u_scene, p, 0).rgb;
  ${l?"c = refractContributions(p,c);":""}
  g_pixed = false;
  if (${b?"u_pixOn > 0.5":"false"}) { if (u_sprOn > 0.5) {
${t||c||u?"      vec4 sl = texelFetch(u_sprLayer, p, 0); if (sl.a > 0.5) { g_spr = true; g_pixed = true; return u_toneOn > 0.5 ? toneAt(sl.rgb, artPixel) : sl.rgb; }":"      vec4 sl = texelFetch(u_sprLayer, p, 0) * 255.0; if (sl.a > 127.0) { int v = int(sl.r + 0.5), ci = v >= 100 ? v - 100 : rampAt(int(sl.g + 0.5), int(sl.b + 0.5) + v - 8); g_spr = true; g_pixed = true; vec3 color = u_pal[clamp(ci, 0, u_n - 1)]; return u_toneOn > 0.5 ? toneAt(color, artPixel) : color; }"} }
    if (${_?"u_paintOn":"false"}) {
      vec3 paint = texelFetch(u_crispScene, p, 0).rgb;
      float through = 1.0 - texelFetch(u_crispDepth, p, 0).r;
      if (through > 0.01) {
        vec3 base = pixColour(p, clamp((c - paint) / through, 0.0, 1.0));
        if (g_pixed) c = paint + base * through;
      }
    } else c = pixColour(p, c);
  }
  // outline: this pixel sits clearly behind a neighbour, so it is the edge of something nearer
  ivec2 mx = textureSize(u_depth, 0) - 1;
  float dc = texelFetch(u_depth, p, 0).r;
  float dl = texelFetch(u_depth, clamp(p - ivec2(1, 0), ivec2(0), mx), 0).r, dr = texelFetch(u_depth, clamp(p + ivec2(1, 0), ivec2(0), mx), 0).r;
  float du = texelFetch(u_depth, clamp(p + ivec2(0, 1), ivec2(0), mx), 0).r, db = texelFetch(u_depth, clamp(p - ivec2(0, 1), ivec2(0), mx), 0).r;
  // glass bends what is behind it: the picture is looked up a little to one side, by how the thickness of glass changes across this pixel
  ${o?"":`{ vec2 gg = vec2(texelFetch(u_depth, clamp(p + ivec2(1, 0), ivec2(0), mx), 0).g - texelFetch(u_depth, clamp(p - ivec2(1, 0), ivec2(0), mx), 0).g, texelFetch(u_depth, clamp(p + ivec2(0, 1), ivec2(0), mx), 0).g - texelFetch(u_depth, clamp(p - ivec2(0, 1), ivec2(0), mx), 0).g);
    if (texelFetch(u_depth, p, 0).g + abs(gg.x) + abs(gg.y) > 0.0) c = texelFetch(u_scene, clamp(p + ivec2(round(gg * u_refract)), ivec2(0), mx), 0).rgb; }`}
  // where a diorama asks for it, a pixel with nearer things close round it is shaded: what moves still sits in its own shadow
  if (u_ao > 0.0) { float occ = 0.0;
    for (int i = 0; i < 8; i++) { float dd = (dc - texelFetch(u_depth, clamp(p + AOT[i], ivec2(0), mx), 0).r) / u_aor; if (dd > 0.08 && dd < 3.0) occ += min(1.0, dd); } c *= 1.0 - u_ao * min(1.0, occ / 4.0); }
  // part lines (a diorama's look.lines): the near side of a break in depth takes a darker shade of its own colour, or a lighter one
  // where the break is toward the light (up or to the left), as pixel art outlines a thing. (Second differences, so a floor that
  // only recedes is not a break)
  float dl2 = texelFetch(u_depth, clamp(p - ivec2(2, 0), ivec2(0), mx), 0).r, dr2 = texelFetch(u_depth, clamp(p + ivec2(2, 0), ivec2(0), mx), 0).r;
  float du2 = texelFetch(u_depth, clamp(p + ivec2(0, 2), ivec2(0), mx), 0).r, db2 = texelFetch(u_depth, clamp(p - ivec2(0, 2), ivec2(0), mx), 0).r;
  // (a dab left out of outlines writes no depth, -1: a neighbour like that is taken as level with this pixel, and such a pixel takes
  // no line, so where one ground that is left out meets one that is not, no line runs along the seam)
  if (dl < -0.5) dl = dc; if (dr < -0.5) dr = dc; if (du < -0.5) du = dc; if (db < -0.5) db = dc; if (dl2 < -0.5) dl2 = dc; if (dr2 < -0.5) dr2 = dc; if (du2 < -0.5) du2 = dc; if (db2 < -0.5) db2 = dc;
  // (a break in depth must show two pixels out as well as one: a hole in a surface, a pixel wide, where what lies under it shows
  // through, is not the edge of anything)
  if (u_lines > 0.0 && dc > -0.5 && !(g_pixed && u_ol > 0.5)) { float sx = min(dl + dr, dl2 + dr2) - 2.0 * dc, sy = min(du + db, du2 + db2) - 2.0 * dc;
    if (max(sx, sy) > u_lineGap) { bool litSide = sx >= sy ? dl > dr : du > db; c *= litSide ? u_lineLit : u_lineK; } }
  float dm = dc - max(2.0 * dc - min(dl + dr, dl2 + dr2), 2.0 * dc - min(du + db, du2 + db2));   // second difference, so a receding floor is not an edge
  if (u_edge > 0.0 && dc > -0.5 && dc - dm > u_edge) {
    if (u_remapLine > 0) return glassAir(u_out[u_remapLine - 1], p, dc, vec2(textureSize(u_depth, 0)));
    c = u_line;
    if (u_toneOn > 0.5) return toneAt(c, artPixel);
  }
  ${o?"return glassAir(c, p, dc, vec2(textureSize(u_depth, 0)));":""}
  ${o?"":"else {"}
${n?"    vec3 constrained; if (constrainPalette(p, c, constrained)) { g_constrained = true; return constrained; }":""}
    if (u_toneOn > 0.5) return toneAt(c, artPixel);
    ivec2 grid=${x?"markCoordinates(p,artPixel)":"p"};
    float th = (BAYER[(grid.x & 3) + ((grid.y & 3) << 2)] + 0.5) / 16.0 - 0.5;
    c = clamp(c + th * u_dither, 0.0, 1.0);
  ${o?"":"}"}
  vec3 best = u_pal[0]; float bd = 1e9; int bi = 0;
  for (int i = 0; i < u_pal.length(); i++) {
    if (i >= u_n) break;
    vec3 df = c - u_pal[i];
    float d = u_luma > 0.5 ? abs(dot(df, vec3(0.299, 0.587, 0.114))) : dot(df * df, vec3(0.30, 0.55, 0.15));
    if (d < bd) { bd = d; best = u_pal[i]; bi = i; }
  }
  bool lit = texelFetch(u_depth, p, 0).b > 0.3 + ((BAYER[(p.x & 3) + ((p.y & 3) << 2)] + 0.5) / 16.0 - 0.5) * 0.3;
  return glassAir(u_grade > 0.5 ? (lit ? u_outl[bi] : u_out[bi]) : best, p, dc, vec2(textureSize(u_depth, 0)));
}
bool like(vec3 a, vec3 b) { vec3 d = abs(a - b); return max(d.r, max(d.g, d.b)) < 0.004; }
vec3 lookAt(ivec2 p) {
  if (${y?"u_colored > 0.5":"false"}) {
${n?"    vec3 constrained; if (constrainPalette(p, pixelNative(p), constrained)) { g_constrained = true; return constrained; }":""}
    vec3 c = pixelResolve(p); vec4 dq = texelFetch(u_crispDepth, p, 0);
    if (u_grade > 0.5 && dq.b > 0.3 + ((BAYER[(p.x & 3) + ((p.y & 3) << 2)] + 0.5) / 16.0 - 0.5) * 0.3) { for (int j = 0; j < u_out.length(); j++) { if (j >= u_n) break; if (like(c, u_out[j])) { c = u_outl[j]; break; } } }   // under a carried light
    return glassAir(c, p, dq.r, vec2(textureSize(u_crispScene, 0))); }
  return plainAt(p);
}
float depthAt(ivec2 p) { return ${y?"u_colored > 0.5":"false"} ? texelFetch(u_crispDepth, p, 0).r : texelFetch(u_depth, p, 0).r; }
void main(){
  ivec2 p = ivec2(gl_FragCoord.xy);
  if (u_bars > 0.0 && abs(gl_FragCoord.y / float(textureSize(${y?"u_crispScene":"u_scene"}, 0).y) - 0.5) > 0.5 - u_bars) { o = vec4(0.0, 0.0, 0.0, 1.0); return; }   /* letterbox bars, when a diorama asks for them */
${t?"  p = waterPixel(p);":""}
  if (u_bypass > 0.5) { o = vec4(texelFetch(u_scene, p, 0).rgb, 1.0); return; }
  vec3 c0 = lookAt(p);
  o = vec4(c0, (g_spr${n?" || g_constrained":""}) && u_markA > 0.5 ? 0.5 : 1.0);
}`,R=`#version 300 es
precision highp float; precision highp int;
uniform sampler2D u_look, u_dep;
uniform highp sampler2D u_detailOwners;
uniform float u_keep, u_lineClean;
uniform bool u_scopedOnly, u_hasDetailFlags, u_detailWater, u_protectGaps;
out vec4 o;
${A}
${w}
bool like(vec3 a, vec3 b) { vec3 d = abs(a - b); return max(d.r, max(d.g, d.b)) < 0.004; }
vec3 at(ivec2 p) { return texelFetch(u_look, clamp(p, ivec2(0), textureSize(u_look, 0) - 1), 0).rgb; }
float dp(ivec2 p) { ivec2 q = clamp(p, ivec2(0), textureSize(u_dep, 0) - 1); return texelFetch(u_look, q, 0).a < 0.75 ? 0.5 : texelFetch(u_dep, u_detailWater ? waterPixel(q) : q, 0).r; }
const ivec2 N8[8] = ivec2[8](ivec2(-1, 0), ivec2(1, 0), ivec2(0, -1), ivec2(0, 1), ivec2(-1, -1), ivec2(1, -1), ivec2(-1, 1), ivec2(1, 1));
int detailFlags(ivec2 p) {
  return u_hasDetailFlags ? detailAt(u_detailOwners, u_detailWater ? waterPixel(p) : p) : 0;
}
bool protects(int flags) { return (flags & 6) != 0; }
int likes(ivec2 p, vec3 c, out ivec2 one) { int n = 0; one = p; for (int i = 0; i < 8; i++) if (like(c, at(p + N8[i]))) { n++; one = p + N8[i]; } return n; }
void main(){
  ivec2 p = ivec2(gl_FragCoord.xy); vec3 c0 = at(p); ivec2 q, q2;
  float alpha = texelFetch(u_look, p, 0).a;
  int flags = detailFlags(p);
  if (alpha < 0.75 || (flags & 2) != 0 || (u_scopedOnly && (flags & 1) == 0)) {
    o = vec4(c0, 1.0); return;
  }
  if (u_protectGaps && protectedGap(u_detailOwners, u_dep, u_detailWater ? waterPixel(p) : p)) {
    o = vec4(c0, 1.0); return;
  }
  // outlines: a notch (an empty pixel with things on three or four sides) is filled from them, a bump (a pixel of a thing with
  // nothing on three or four sides) is taken off, so the edge of a thing against the background runs clean
  { bool e0 = dp(p) >= 0.995; int en = 0;
    for (int i = 0; i < 4; i++) {
      ivec2 q = clamp(p + N8[i], ivec2(0), textureSize(u_look, 0) - 1);
      if (dp(q) >= 0.995) en++;
      if (u_hasDetailFlags && (e0 || (flags & 8) == 0) &&
          protects(detailFlags(q))) { o = vec4(c0, 1.0); return; }
    }
    if (!e0 && en > 0 && protects(flags)) { o = vec4(c0, 1.0); return; }
    if (e0 && en <= 1) { int kb = 0, ib = -1; for (int i = 0; i < 4; i++) { if (dp(p + N8[i]) >= 0.995) continue; int k = 0; for (int j = 0; j < 4; j++) if (like(at(p + N8[i]), at(p + N8[j]))) k++; if (k > kb) { kb = k; ib = i; } }
      if (ib >= 0) { o = vec4(at(p + N8[ib]), 1.0); return; } }
    if (!e0 && en >= 3) { for (int i = 0; i < 4; i++) if (dp(p + N8[i]) >= 0.995) { o = vec4(at(p + N8[i]), 1.0); return; } } }
  /* the line cleaner (an option): a one-pixel kink in a straight edge between two colours is taken off (a pixel with one colour across
     from it and on both sides, its own colour carrying on straight behind it, takes the other colour: a bump, or a dent, filled);
     and on a dark line one pixel thick, the extra pixel at the inside corner of a step (a double) takes the colour beside it, so the
     line meets corner to corner as a pixel artist draws it */
  if (u_lineClean > 0.5) {
    for (int k = 0; k < 4; k++) { ivec2 d = N8[k], e = ivec2(d.y, d.x); vec3 X = at(p + d);
      if (like(X, c0) || !like(at(p + e), X) || !like(at(p - e), X)) continue;
      if (like(at(p - d), c0) && like(at(p - d + e), c0) && like(at(p - d - e), c0)) { o = vec4(X, 1.0); return; } }
    float l0 = dot(c0, vec3(0.3, 0.55, 0.15));
    for (int k = 4; k < 8; k++) { ivec2 dg = N8[k], h = ivec2(dg.x, 0), v = ivec2(0, dg.y);
      if (!like(at(p + h), c0) || !like(at(p + v), c0) || like(at(p + dg), c0) || like(at(p - h), c0) || like(at(p - v), c0)) continue;
      // (the line goes on past both arms, and is darker than what lies on the other side of the corner)
      bool goH = like(at(p + 2 * h), c0) || like(at(p + 2 * h - v), c0), goV = like(at(p + 2 * v), c0) || like(at(p + 2 * v - h), c0);
      vec3 a = at(p - h), b = at(p - v);
      if (goH && goV && dot(a, vec3(0.3, 0.55, 0.15)) > l0 + 0.06 && dot(b, vec3(0.3, 0.55, 0.15)) > l0 + 0.06) { o = vec4(like(a, b) ? a : at(p - h - v), 1.0); return; } } }
  int n = likes(p, c0, q);
  bool speck = n == 0 || (n == 1 && likes(q, c0, q2) == 1);
  if (speck) {
    vec3 nb[8]; for (int i = 0; i < 8; i++) nb[i] = at(p + N8[i]);
    int kb = 0; int ib = 0;
    for (int i = 0; i < 8; i++) { if (like(nb[i], c0)) continue; int k = 0; for (int j = 0; j < 8; j++) if (like(nb[i], nb[j])) k++; if (k > kb) { kb = k; ib = i; } }
    float lum0 = dot(c0, vec3(0.3, 0.55, 0.15)), lum1 = dot(nb[ib], vec3(0.3, 0.55, 0.15));
    if (kb >= 3 && abs(dp(p) - dp(p + N8[ib])) < 0.03 && abs(lum0 - lum1) < u_keep) c0 = nb[ib];
  }
  o = vec4(c0, 1.0);
}`,h=`#version 300 es
precision highp float;
uniform sampler2D u_src; out vec4 o;
void main() { o = vec4(texelFetch(u_src, ivec2(gl_FragCoord.xy), 0).rgb, 1.0); }`,E=`#version 300 es
precision highp float; precision highp int;
uniform highp sampler2D u_anc, u_dat, u_sprTex; uniform mat4 u_view, u_proj; uniform vec2 u_vp, u_rng; uniform float u_time, u_keep, u_ortho; uniform vec4 u_rmpN4[16];
flat out ivec2 v_a; flat out ivec4 v_i; flat out float v_dA, v_axial; flat out vec3 v_P, v_N;
${u?"flat out int v_relightOwner;":""}
vec4 sprT(int x, int y) { return texelFetch(u_sprTex, ivec2(x, y), 0); }
int rlen(int r) { return int(u_rmpN4[r >> 2][r & 3] + 0.5) & 15; }
void main() {
  gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
  int i = gl_InstanceID; ivec2 b = ivec2((i & 255) * 3, i >> 8);
  vec4 t0 = texelFetch(u_anc, b, 0), t1 = texelFetch(u_anc, b + ivec2(1, 0), 0), t2 = texelFetch(u_anc, b + ivec2(2, 0), 0);
  int k = int(t2.x + 0.5); vec4 E0 = sprT(0, k), E1 = sprT(1, k);
  if (t1.w >= u_keep * E1.w) return;
  int j = int(t0.w + 0.5); vec4 m2 = texelFetch(u_dat, ivec2(((j & 511) << 2) + 2, j >> 9), 0), m3 = texelFetch(u_dat, ivec2(((j & 511) << 2) + 3, j >> 9), 0);
  if ((int(m2.w) & 32768) != 0) return;
  ${u?"v_relightOwner = j;":""}
  vec3 pos = t0.xyz;
  if (int(m2.w + 0.5) % 16 == 11) { pos.x += m3.z * sin(u_time * m3.y + pos.y * 1.3 + pos.z * 0.9 + m3.x); pos.y += m3.z * 0.6 * sin(u_time * m3.y * 1.3 + pos.x * 1.1 + m3.x); }
  vec4 cam = u_view * vec4(pos, 1.0); if (cam.z > -0.05) return;
  vec4 clip = u_proj * cam; ivec2 a = ivec2(floor((clip.xy / clip.w * 0.5 + 0.5) * u_vp));
  vec3 N = t1.xyz, vn = mat3(u_view) * N, c = cam.xyz;
  float facing = u_ortho > 0.5 ? -vn.z : dot(vn, c) / length(c); if (abs(facing) > 0.95) return;
  vec2 dir = u_ortho > 0.5 ? vn.xy : vec2(-vn.x * c.z + c.x * vn.z, -vn.y * c.z + c.y * vn.z); float dl = length(dir); if (dl < 1e-12) return; dir /= dl;
  int cat = dir.y > 0.38 ? 0 : dir.y < -0.38 ? 3 : dir.x > 0.0 ? 1 : 2;
  float first = cat == 0 ? E0.x : cat == 3 ? E1.x : E0.z, cnt = cat == 0 ? E0.y : cat == 3 ? E1.y : E0.w; if (cnt < 0.5) return;
  int s = int(first + 0.5) + min(int(cnt + 0.5) - 1, int(floor(t2.w * cnt))), r = int(t2.y + 0.5), band = clamp(int(floor(t2.z * float(rlen(r)))), 0, rlen(r) - 1);
  float dA = clamp((-cam.z - u_rng.x) / (u_rng.y - u_rng.x), 0.0, 1.0);
  vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
  gl_Position = vec4((vec2(a) + 0.5 + corner * 8.0) / u_vp * 2.0 - 1.0, dA * 2.0 - 1.0, 1.0);
  v_a = a; v_i = ivec4(s, cat, r, band); v_dA = dA; v_axial = -cam.z; v_P = pos; v_N = N; }`,F=`#version 300 es
precision highp float; precision highp int;
uniform highp sampler2D u_sprTex, u_depth, u_idxTex, u_pixTex, u_dat; uniform mat4 u_pview; uniform vec3 u_peye; uniform float u_tanF, u_asp, u_portho, u_eGap, u_tol;
uniform mat4 u_proj; uniform vec2 u_vp; uniform float u_ortho; uniform vec4 u_splatPlane, u_spriteCover;
flat in ivec2 v_a; flat in ivec4 v_i; flat in float v_dA, v_axial; flat in vec3 v_P, v_N;
${u?Ou+"flat in int v_relightOwner;":""}
layout(location=0) out vec4 o;
layout(location=1) out vec4 cover;
${W0}
${g??""}
${t?ka(r,a,i):""}
${c?Fr(d):""}
${t||c||u?`
uniform vec3 u_waterSpritePalette[${_r}];
uniform vec4 u_rmp4[128], u_rmpN4[16];
int spriteColor(int v) {
  if (v >= 100) return clamp(v - 100, 0, u_waterSpritePalette.length() - 1);
  int index = v_i.z;
  int count = int(u_rmpN4[index >> 2][index & 3] + 0.5) & 15;
  int offset = index * 8 + clamp(v_i.w + v - 8, 0, max(0, count - 1));
  return clamp(int(u_rmp4[offset >> 2][offset & 3] + 0.5), 0, u_waterSpritePalette.length() - 1);
}
`:""}
const ivec2 EOD[4] = ivec2[4](ivec2(0, 1), ivec2(1, 0), ivec2(-1, 0), ivec2(0, -1)), ETD[4] = ivec2[4](ivec2(1, 0), ivec2(0, -1), ivec2(0, 1), ivec2(1, 0));
vec4 sprT(int x, int y) { return texelFetch(u_sprTex, ivec2(x, y), 0); }
int dabAt(ivec2 q) { ivec2 s = textureSize(u_idxTex, 0); if (q.x < 0 || q.y < 0 || q.x >= s.x || q.y >= s.y) return -1;
  vec4 e = texelFetch(u_idxTex, q, 0) * 255.0; return int(e.r + 0.5) + int(e.g + 0.5) * 256 + int(e.b + 0.5) * 65536 - 1; }
vec4 pixA(int i) { return texelFetch(u_pixTex, ivec2((i & 1023) * 2, i >> 10), 0); }
vec4 pixB(int i) { return texelFetch(u_pixTex, ivec2((i & 1023) * 2 + 1, i >> 10), 0); }
vec3 hitAt(ivec2 q, int i, vec3 n) { ivec2 sz = textureSize(u_idxTex, 0);
  vec3 v = vec3(((float(q.x) + 0.5) / float(sz.x) * 2.0 - 1.0) * u_tanF * u_asp, ((float(q.y) + 0.5) / float(sz.y) * 2.0 - 1.0) * u_tanF, -1.0);
  vec3 o0 = u_portho > 0.5 ? u_peye + transpose(mat3(u_pview)) * vec3(v.xy, 0.0) : u_peye;
  vec3 d = transpose(mat3(u_pview)) * (u_portho > 0.5 ? vec3(0.0, 0.0, -1.0) : v); vec3 c = texelFetch(u_dat, ivec2((i & 511) << 2, i >> 9), 0).xyz;
  float den = dot(n, d), s = abs(den) > 1e-6 ? dot(n, c - o0) / den : 0.0; return s > 0.0 ? o0 + d * s : c; }
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy), d = p - v_a, od = EOD[v_i.y], td = ETD[v_i.y]; int s = v_i.x;
  vec4 I = sprT(0, 32 + s); int w = int(I.x + 0.5), h = int(I.y + 0.5), sk = int(I.w + 0.5), rr = d.x * od.x + d.y * od.y - 1 + sk, cc = d.x * td.x + d.y * td.y + int(I.z + 0.5);
  if (rr < 0 || rr >= h || cc < 0 || cc >= w) discard;
  int k = rr * w + cc; vec4 t = sprT(1 + (k >> 2), 32 + s); int v = int(t[k & 3] + 0.5); if (v == 0) discard;
  ${g?`
  vec3 inView = axialPosition(gl_FragCoord.xy, v_axial, u_vp);
  if (sectionMargin(transpose(mat3(u_pview)) * (inView - u_pview[3].xyz), v_axial) < 0.0) discard;
  `:""}
  cover = vec4(0.0);
  if (any(notEqual(u_splatPlane.xyz, vec3(0.0))) || any(notEqual(u_spriteCover.xyz, vec3(0.0)))) {
    vec4 at = vec4(axialPosition(gl_FragCoord.xy, v_axial, u_vp), 1.0);
    if (dot(u_splatPlane, at) < 0.0) discard;
    if (any(notEqual(u_spriteCover.xyz, vec3(0.0))) && dot(u_spriteCover, at) >= 0.0) cover = vec4(1.0);
  }
  float dp = texelFetch(u_depth, p, 0).r;
  if (dp < 0.995) {
    if (dp < v_dA - 0.008) discard;   // (something nearer stands here)
    if (rr >= sk) { int j = dabAt(p); bool other;   // (the root rows lie over the thing itself; the rest only past its own surface)
      if (j < 0 || pixA(j).x < 0.5) other = dp - v_dA > u_eGap;
      else { vec4 A = pixA(j), B = pixB(j); other = abs(dot(hitAt(p, j, vec3(A.w, B.x, B.y)) - v_P, v_N)) > u_tol; }
      if (!other) discard; } }
  ${t||c||u?`
  vec3 color = u_waterSpritePalette[spriteColor(v)];
  ${u?"vec4 gain = relightAt(v_relightOwner); if (gain.w > 0.0) color = min(vec3(1.0), color * gain.rgb);":""}
  ${t?"vec3 mark; color = waterPaint(color,gl_FragCoord.xy,u_vp,v_axial,mark);":""}
  ${c?"color = envMedia(color,gl_FragCoord.xy,u_vp,v_axial);":""}
  o = vec4(color,1.0);`:"o = vec4(float(v), float(v_i.z), float(v_i.w), 255.0) / 255.0;"} }`,B=T.replace("out vec4 o;","out ivec4 o;").replace(/void main\(\)\{[\s\S]*$/,"void main(){ ivec2 p = ivec2(gl_FragCoord.xy); ivec3 k = keyCalc(p); o = ivec4(k, k.x == -99999 ? 0 : 1); }");return{POST_VS:k,POST_FS:T,KEY_FS:B,CLEAN_FS:R,COPY_FS:h,SPR_VS:E,SPR_FS:F}}function Ax(e){return e.replace("if (u_lampN > 0 &&","if (false &&").replace("if (u_fineOn > 0.5 && plain","if (false && plain").replace("if (i >= u_azn) break;","break;")}function wc(e,{ascii:t,specialize:r=!0,sampleCoverage:a,coverageRules:i,stableDetail:n,cutaway:s,airflow:o,footprintGLSL:l,screenPrintGLSL:f,spriteReconstructionGLSL:c,pbrGLSL:d}={}){let u=sr(e);try{let S=function(){if(T)throw new Error("The Ink Studio splat pipeline has been disposed")},L=function(){let P=u.allocate("TransformFeedback"),j=u.allocate("Buffer"),U=u.allocate("VertexArray"),O=u.allocate("VertexArray");e.bindVertexArray(U),e.bindBuffer(e.ARRAY_BUFFER,M),e.enableVertexAttribArray(1),e.vertexAttribIPointer(1,1,e.INT,0,0),e.bindVertexArray(O),e.bindBuffer(e.ARRAY_BUFFER,B),e.enableVertexAttribArray(0),e.vertexAttribPointer(0,2,e.FLOAT,!1,0,0),e.bindBuffer(e.ARRAY_BUFFER,M),e.enableVertexAttribArray(1),e.vertexAttribIPointer(1,1,e.INT,0,0),e.vertexAttribDivisor(1,1),e.bindBuffer(e.ARRAY_BUFFER,j);for(let q=0;q<I.length;q++)e.enableVertexAttribArray(q+2),e.vertexAttribPointer(q+2,4,e.FLOAT,!1,D,q*16),e.vertexAttribDivisor(q+2,1);return{transform:P,buffer:j,source:U,raster:O,capacity:0}};var m=S,g=L;let{vertex:p,fragment:v}=qi(t,a,{coverageRules:i,stableDetail:n,airflow:o}),x=u.program(p,v),b=new Map,y,_=!1,A,w,k,T=!1,R=0,h=0,E=!1,F=u.allocate("VertexArray");e.bindVertexArray(F);let B=u.allocate("Buffer");e.bindBuffer(e.ARRAY_BUFFER,B);let z=new Float32Array([-1,-1,1,-1,-1,1,1,1]);e.bufferData(e.ARRAY_BUFFER,z,e.STATIC_DRAW),e.enableVertexAttribArray(0),e.vertexAttribPointer(0,2,e.FLOAT,!1,0,0);let M=u.allocate("Buffer");e.bindBuffer(e.ARRAY_BUFFER,M),e.enableVertexAttribArray(1),e.vertexAttribIPointer(1,1,e.INT,0,0),e.vertexAttribDivisor(1,1),e.bindVertexArray(null),e.bindBuffer(e.ARRAY_BUFFER,null);let I=["highBounds","highConic","nativeBounds","nativeConic","contourColor","contourDepth","contourStyle"],D=I.length*16;return{programFor(P){if(S(),P?.water||P?.portal||P?.instances||P?.contributions||P?.marks||P?.engraving||P?.footprints||P?.masked||P?.layeredGlass||P?.materialStyles||P?.environment||P?.relighting||P?.optical||P?.cutaway||P?.spriteReconstruction||P?.facingColors||P?.splatPaint||P?.depthMeshProxy||P?.gaussianProxy||P?.coverageVote||P?.coverageFilter||P?.gaussianMaterials||P?.surfaceOrder||P?.gaussianFilter||P?.pbr||P?.gaussianDegree!==void 0){let j=!!P.footprints,U=!!P.engraving,O=!!P.water,q=!!P.portal,W=!!P.airPockets,Y=!!P.layered,K=!!P.atlas,ae=!!P.instances,te=!!P.contributions,pe=!!P.masked,oe=!!P.textured,$=!!P.layeredGlass,ne=!!P.materialStyles,G=!!P.environment,J=!!P.emitterFog,X=!!P.relighting,re=!!P.optical,V=+W+2*Y+4*K+8*O+16*q+32*ae+64*te+128*pe+256*oe+512*$+1024*ne+2048*G+4096*X+8192*re+16384*!!P.cutaway+32768*J+65536*j+131072*U+262144*!!P.spriteReconstruction+524288*!!P.facingColors+1048576*((P.gaussianDegree??-1)+1)+8388608*!!P.splatPaint+16777216*!!P.gaussianProxy+33554432*!!P.coverageVote+67108864*!!P.gaussianMaterials+134217728*!!P.surfaceOrder+268435456*!!P.depthMeshProxy+536870912*!!P.marks+1073741824*!!P.coverageFilter+2147483648*!!P.gaussianFilter+4294967296*!!P.pbr+8589934592*!!P.pbrSpecularSampling+17179869184*!!P.pbrBands;if(!b.has(V)){let Z=qi(t,a,{water:O,airPockets:W,layered:Y,atlas:K,portal:q,instances:ae,pbr:P.pbr?(P.pbrSpecularSampling?`#define INK_PBR_FOOTPRINT
`:"")+(P.pbrBands?`#define INK_PBR_BANDS
`:"")+d:void 0,contributions:te,masked:pe,textured:oe,layeredGlass:$,coverageRules:i,materialStyles:ne,environment:G,emitterFog:J,relighting:X,optical:re,stableDetail:n,airflow:o,footprints:j,footprintGLSL:l,screenPrintGLSL:f,engraving:U,marks:P.marks,facingColors:P.facingColors,gaussianDegree:P.gaussianDegree,splatPaint:P.splatPaint,gaussianProxy:P.gaussianProxy,depthMeshProxy:P.depthMeshProxy,gaussianMaterials:P.gaussianMaterials,gaussianFilter:P.gaussianFilter,surfaceOrder:P.surfaceOrder,coverageVote:P.coverageVote,coverageFilter:P.coverageFilter,spriteReconstruction:P.spriteReconstruction?c:void 0,cutaway:P.cutaway?s:void 0});b.set(V,u.program(Z.vertex,Z.fragment))}return b.get(V)}if(P?.sharedContours&&!t){if(w===void 0)try{let j=qi(void 0,a,{coverageRules:i,stableDetail:n,airflow:o,sharedContours:!0});w=u.program(j.vertex,j.fragment,I),w.sharedContours=!0}catch(j){if(e.isContextLost())throw j;w=null}if(w)return w}if(!r||_||P?.lamps!==!1||P.fine!==!1||P.textZones!==!1)return x;if(!y)try{y=u.program(Ax(p),v)}catch(j){if(e.isContextLost())throw j;return _=!0,x}return y},setOrder(P,j=!1){if(S(),!(P instanceof Int32Array)||j&&P.length%2)throw new TypeError("Draw order must be an Int32Array with the selected stride");e.bindBuffer(e.ARRAY_BUFFER,M),P.byteLength>R?(e.bufferData(e.ARRAY_BUFFER,P,e.DYNAMIC_DRAW),R=P.byteLength):P.length&&e.bufferSubData(e.ARRAY_BUFFER,0,P),j!==E&&(e.bindVertexArray(F),e.vertexAttribIPointer(1,1,e.INT,j?8:0,0),j?(e.enableVertexAttribArray(2),e.vertexAttribIPointer(2,1,e.INT,8,4),e.vertexAttribDivisor(2,1)):e.disableVertexAttribArray(2),e.bindVertexArray(null),E=j),h=P.length/(j?2:1)},draw(P=h,j=F){if(S(),!Number.isInteger(P)||P<0||j===F&&P>h)throw new RangeError("Invalid splat draw count");P&&(e.bindVertexArray(j),e.drawArraysInstanced(e.TRIANGLE_STRIP,0,4,P))},get count(){return h},projectContours(){if(S(),E)throw new Error("Shared contour projection requires direct splat indices");h&&(k??(k=L()),k.capacity<h&&(k.capacity=h,e.bindBuffer(e.ARRAY_BUFFER,k.buffer),e.bufferData(e.ARRAY_BUFFER,h*D,e.DYNAMIC_COPY),e.bindBuffer(e.ARRAY_BUFFER,null)),e.bindVertexArray(k.source),e.enable(e.RASTERIZER_DISCARD),e.bindTransformFeedback(e.TRANSFORM_FEEDBACK,k.transform),e.bindBufferBase(e.TRANSFORM_FEEDBACK_BUFFER,0,k.buffer),e.beginTransformFeedback(e.POINTS),e.drawArrays(e.POINTS,0,h),e.endTransformFeedback(),e.bindBufferBase(e.TRANSFORM_FEEDBACK_BUFFER,0,null),e.bindTransformFeedback(e.TRANSFORM_FEEDBACK,null),e.disable(e.RASTERIZER_DISCARD))},drawProjectedContours(){if(S(),!!h){if(!k)throw new Error("Project the splats before drawing shared contours");e.bindVertexArray(k.raster),e.drawArraysInstanced(e.TRIANGLE_STRIP,0,4,h)}},drawSubset(P){if(S(),!(P instanceof Int32Array))throw new TypeError("Subset order must be an Int32Array");P.length&&(A||(A={vao:u.allocate("VertexArray"),buffer:u.allocate("Buffer")},e.bindVertexArray(A.vao),e.bindBuffer(e.ARRAY_BUFFER,B),e.enableVertexAttribArray(0),e.vertexAttribPointer(0,2,e.FLOAT,!1,0,0),e.bindBuffer(e.ARRAY_BUFFER,A.buffer),e.enableVertexAttribArray(1),e.vertexAttribIPointer(1,1,e.INT,0,0),e.vertexAttribDivisor(1,1)),A.indices!==P&&(e.bindBuffer(e.ARRAY_BUFFER,A.buffer),e.bufferData(e.ARRAY_BUFFER,P,e.DYNAMIC_DRAW),A.indices=P),e.bindVertexArray(A.vao),e.drawArraysInstanced(e.TRIANGLE_STRIP,0,4,P.length))},dispose(){T||(T=!0,u.dispose())}}}catch(p){throw u.dispose(),p}}var Nu=17,kc=18,Tc=19,Ec=20,K0=new Map([["fog",0],["box",1],["sphere",2],["shaft",3]]),$o=[0,0,0],Rx=e=>Math.round(255*Math.max(0,Math.min(1,e))),Sx=e=>[e>>16&255,e>>8&255,e&255].map(t=>t/255);function Fx(e,t,r){let a=K0.get(e.type),i=e.min??e.at??e.from??[0,e.bottom??-1e20,0],n=e.max??e.axis??[0,e.top??1e20,0];t.set([...i,a,...n,e.height??0,...e.rgb,e.density,e.near,e.far??1e20,e.radius??0,+!!e.lit],r)}function zx(e,t,r){let a=[...e.map(s=>s.paletteField),t?.paletteField];if(!a.some(s=>s?.strength))return{rows:[],fog:!1,card:-1};let i=new Float32Array(a.length*8),n=[];return a.forEach((s,o)=>{if(!s?.strength)return;let l=r+a.length*2+n.length/4;if(s.stops)for(let{at:c,rgb:d}of s.stops)n.push(...d,c);else for(let c=0;c<=128;c++)n.push(...s.sampleUnit(c/128),0);let f=["depth","altitude","density","light"].indexOf(s.source);i.set([s.stops?1:2,f,s.low,s.span,l,s.stops?.length??129,s.strength,e[o]?.step??0],o*8)}),{rows:[...i,...n],fog:e.some(s=>s.paletteField),card:t?.paletteField?.strength?r+2*e.length:-1}}function X0(e,t,{table:r,textureUnit:a},i,n){let s=n.KIT,o=n.EnvironmentFrame??s?.environmentFrame,l=n.SkyEnvironment??s?.skyEnvironment,f=n.CelestialTracks??s?.celestialTracks,c=n.ArtDirection??s?.artDirection,d=n.HorizonBands??s?.horizonBands,u,m,g,p,v,x,b=new WeakMap;function y(A){return e.activeTexture(e.TEXTURE0+A),t.texture()}function _(A,w,k,T,R,h,E,F){if(w.environment===!1||!o||!l)return null;let B=w.skyEnvironment??A.skyEnvironment,z=w.cloudField??A.cloudField,M=w.atmosphere===!1?[]:A.atmosphere??[],S=w.horizonBands??A.look?.horizonBands,I=w.celestialTracks??A.celestialTracks;if(!B&&!z&&!M.length&&!S&&!I)return null;let D=c?.prepare(A.look?.artDirection,w.artDirection),L=o.timeline(A,w,T,D,s?.weather?.tracks),P=Sx(A.pal[0]),j=f?.settings(A.celestialTracks,w.celestialTracks)?.frame(L.skyTime),U=l.withCelestials(L.environment?.sky,j,P),O=E?l.forReflection(U):U,q=Or(k),W=q.eye.map((ye,Te)=>ye-k.setback*q.back[Te]),Y,K,ae=o.opticalWeather(A,w,L);if(z&&s?.clouds){let ye;typeof z=="string"?ye=s.clouds.compile(z):(ye=b.get(z),ye||(ye=s.clouds.compile(z),b.set(z,ye)));let{windConfig:Te,flow:Fe}=o.wind(A,w,{...L,weather:ae}),Re=Te&&Te.clouds!==!1?Fe.cloudTravel(0,L.skyTime).map(Oe=>Oe*Te.clouds):void 0;Y=ye.frame(L.skyTime,null,j?.sun?.direction??O?.sun,Re,w.cloudRepresentation??A.cloudRepresentation,void 0,void 0,D?.cloudEdge),K=Y.view?.(W,k.ortho?q.back:null)}let te=K?.card,pe=s?.atmosphere?.prepare(M.filter(ye=>K0.has(ye?.type)),A.pal,void 0,ae?.fogGain,L.skyTime)??[];if(pe.length>16)throw new RangeError("WebGL supports up to "+16+" analytic atmosphere volumes per frame");let oe=Math.atan2(q.back[0],q.back[2]),$=Math.atan2(q.back[1],Math.hypot(q.back[0],q.back[2])),ne=d?.prepare(A.look?.horizonBands,w.horizonBands)?.frame({eye:W,yaw:oe,pitch:$,distance:k.distance-k.setback,parameters:L.environment?.parameters}),G=Y?.visible&&!K;if(!O&&!te&&!pe.length&&!ne&&!G)return null;let J=k.ortho?Math.tan((O?.orthoFov??Math.PI/3)*.5):k.tangent,X=[J*k.aspect,J],re=Math.max(k.distance+2*k.radius,te?K.horizon(q.eye):0),V=!!(O?.celestial||O?.paletteRamp||O?.paletteField||ne||G),Z=V?[]:O?.splats??[],H=4*(pe.length+Z.length),Q=zx(pe,te,H),Se=new Float32Array(H*4+Q.rows.length);Se.set(Q.rows,H*4);for(let ye=0;ye<pe.length;ye++)Fx(pe[ye],Se,ye*16);for(let ye=0;ye<Z.length;ye++){let Te=Z[ye];Se.set([...Te.direction,Te.opacity,...Te.right,Te.size[0],...Te.up,Te.size[1],...Te.color,0],16*(ye+pe.length))}if(u||(e.activeTexture(e.TEXTURE0+Nu),u=r(64,Nu,i)),u.upload(Se),V){x??(x=y(Ec));let ye=new Uint8Array(R*h*4),Te=[0,0,0],Fe=[0,0,0],Re=O&&D?.bands?{...O,bands:D.bands}:O;for(let Oe=0;Oe<h;Oe++)for(let je=0;je<R;je++){let de=(2*(je+.5)/R-1)*X[0],Ue=(2*(Oe+.5)/h-1)*X[1],Ce=1/Math.hypot(de,Ue,1);for(let _e=0;_e<3;_e++)Fe[_e]=P[_e],Te[_e]=(q.right[_e]*de+q.up[_e]*Ue-q.back[_e])*Ce;Re&&l.shade(Re,Te,Fe),ne?.(Te,Fe),G&&Y.paint(W,Te,Fe);let ke=4*(Oe*R+je);for(let _e=0;_e<3;_e++)ye[ke+_e]=Rx(Fe[_e]);ye[ke+3]=255}a(Ec,x),e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,R,h,0,e.RGBA,e.UNSIGNED_BYTE,ye)}else u.bind(Ec);te?(m??(m=y(kc)),a(kc,m),g!==te.pixels&&(e.texImage2D(e.TEXTURE_2D,0,e.RGB32F,te.resolution,te.resolution,0,e.RGB,e.FLOAT,te.pixels),g=te.pixels)):u.bind(kc);let ge=te?.lighting;return ge?(p??(p=y(Tc)),a(Tc,p),v!==ge.cells&&(e.texImage2D(e.TEXTURE_2D,0,e.R32F,ge.width,ge.rows,0,e.RED,e.FLOAT,ge.cells),v=ge.cells)):u.bind(Tc),{reflectionColors:A.water?.reflectionRoutes&&O&&w.reflectionProxies!==!1&&w.reflections!==!1&&w.water!==!1&&[[0,-1,0],[1,0,0],[0,1,0]].map(ye=>l.shade(l.forReflection(O),ye,[0,0,0])),media:!!(te||pe.length),lit:pe.some(ye=>ye.lit),uniforms:{u_envData:Nu,u_envCard:kc,u_envCloudLight:Tc,u_envBackdrop:Ec,u_envEye:q.eye,u_envRight:q.right,u_envUp:q.up,u_envBack:q.back,u_envCamera:[k.tangent*k.aspect,k.tangent,+k.ortho,k.setback],u_envSkyView:X,u_envHorizon:re,u_envBackground:P,u_envHasSky:+!!O,u_envSkySplats:Z.length,u_envSkyStart:pe.length*4,u_envBackdropSampled:+V,u_envZenith:O?.zenith??$o,u_envSkyHorizon:O?.horizon??$o,u_envGround:O?.ground??$o,u_envSun:O?.sun??$o,u_envSunRGB:O?.sunColor??$o,u_envSunParams:[O?.sunEdge??0,O?.sunCore??1,O?.sunStrength??0],u_envEntryPlane:F,u_envFogCount:pe.length,u_envBands:D?.atmosphereBands??0,u_envPaletteFog:+Q.fog,u_envPaletteStart:H,u_envPaletteCard:Q.card,u_envCardSize:te?.resolution??0,u_envCloudHardness:D?.cloudHardness??.5,...te&&{u_envCardFrame:[...te.center,te.radius],u_envCardRight:te.right,u_envCardUp:te.up,u_envCardNormal:te.normal,u_envCloudRGB:te.rgb,u_envCloudHeight:[ge?.low??0,ge?.thickness??1,te.opacity,ge?.probe??0]},...ge&&{u_envCloudStyle:[ge.ambient,ge.strength,ge.rim,ge.daylight],u_envCloudDomain:[...ge.origin,...ge.cell],u_envCloudSun:ge.direction,u_envCloudLightRGB:ge.rgb}}}}return{prepare:_}}var H0=(e,t)=>`#version 300 es
precision highp float;
uniform sampler2D u_source, u_destination, u_cover, u_spriteCover, u_foreground;
uniform sampler2D u_aperture;
uniform vec3 u_origin, u_right, u_up, u_normal, u_eye;
uniform vec4 u_entryPlane;
uniform mat4 u_portalView;
uniform vec3 u_settings;
uniform vec2 u_half, u_size;
uniform int u_opening, u_hasSpriteCover, u_painted;
uniform float u_fade, u_far;
out vec4 o;
${e?Fr(t):""}
bool throughOpening(out float axialDepth) {
  vec2 p = (gl_FragCoord.xy / u_size * 2.0 - 1.0) * u_settings.xy;
  bool ortho = u_settings.z > 0.5;
  mat3 world = transpose(mat3(u_portalView));
  vec3 eye = u_eye + (ortho ? world * vec3(p, 0.0) : vec3(0));
  vec3 ray = world * vec3(ortho ? vec2(0) : p, -1.0);
  float towards = dot(ray, u_normal);
  if (towards >= -1e-7) return false;
  float t = dot(u_origin - eye, u_normal) / towards;
  if (t <= 0.0 || t >= u_far) return false;
  axialDepth = t;
  vec3 at = eye + ray * t;
  if (dot(u_entryPlane, vec4(at, 1.0)) < 0.0) return false;
  vec3 relative = at - u_origin;
  vec2 local = vec2(dot(relative, u_right), dot(relative, u_up)) / u_half;
  if (u_opening == 2 ? dot(local, local) > 1.0 : any(greaterThan(abs(local), vec2(1.0)))) return false;
  if (u_painted != 0) {
    ivec2 size = textureSize(u_aperture, 0);
    vec2 uv = vec2(local.x, -local.y) * 0.5 + 0.5;
    ivec2 cell = clamp(ivec2(uv * vec2(size)), ivec2(0), size - 1);
    if (texelFetch(u_aperture, cell, 0).r < 0.5) return false;
  }
  ivec2 pixel = ivec2(gl_FragCoord.xy);
  return texelFetch(u_cover, pixel, 0).r < 0.5 &&
    (u_hasSpriteCover == 0 || texelFetch(u_spriteCover, pixel, 0).r < 0.5);
}
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy);
  vec3 color = texelFetch(u_source, p, 0).rgb;
  float axialDepth;
  if (u_opening != 0 && throughOpening(axialDepth)) {
    vec4 foreground = texelFetch(u_foreground, p, 0);
    vec3 destination = texelFetch(u_destination, p, 0).rgb;
    ${e?"destination = envMedia(destination, gl_FragCoord.xy, u_size, axialDepth);":""}
    color = foreground.rgb + destination * (1.0 - foreground.a);
  }
  o = vec4(color * (1.0 - u_fade), 1.0);
}`;var Z0=new WeakMap,Y0=[1,0,0,0,1,0,0,0,1],Q0=[0,0,0],Wi=16777215,em=e=>typeof e=="string"&&/^[\w][\w.-]{0,95}$/.test(e),Gu=(e,t)=>Array.isArray(e)&&e.length===t&&Array.from(e).every(r=>Number.isFinite(r)&&Math.abs(r)<=1e6),J0=/^#[\da-f]{6}$/i,Mx=new Set(["id","prototype","position","rotation","scale","palette","damage","opacity","visible"]),Uu=e=>parseInt(e.slice(5)+e.slice(3,5)+e.slice(1,3),16),yn=(e,t)=>e[0]*t[0]+e[1]*t[1]+e[2]*t[2];function Px(e,t){let r=[1/0,1/0,1/0],a=[-1/0,-1/0,-1/0],i=r.slice(),n=a.slice(),s=0;for(let l=0;l<t*16;l+=16){let f=e[l],c=e[l+1],d=e[l+2],u=e[l+3],m=e[l+4],g=e[l+5],p=e[l+6],v=e[l+7],x=e[l+8],b=e[l+9],y=e[l+10],_=e[l+11];if(![f,c,d,u,m,g,p,x,b,y].every(Number.isFinite)||Math.max(Math.abs(f),Math.abs(c),Math.abs(d))>1e6||u<0||u>1e6||!Number.isInteger(v)||v<0||v>Wi||!Number.isInteger(_)||_<0||_%16||_&1536||m<0||x<0||y<0)throw new TypeError("Instance prototypes need finite, stationary baked splats");i[0]=Math.min(i[0],f),n[0]=Math.max(n[0],f),i[1]=Math.min(i[1],c),n[1]=Math.max(n[1],c),i[2]=Math.min(i[2],d),n[2]=Math.max(n[2],d),!(!u||c<-30)&&(r[0]=Math.min(r[0],f),a[0]=Math.max(a[0],f),r[1]=Math.min(r[1],c),a[1]=Math.max(a[1],c),r[2]=Math.min(r[2],d),a[2]=Math.max(a[2],d),s=Math.max(s,m+Math.abs(g)+Math.abs(p),x+Math.abs(g)+Math.abs(b),y+Math.abs(p)+Math.abs(b)))}let o=r[0]===1/0;return{center:o?Q0:r.map((l,f)=>(l+a[f])*.5),extent:o?0:Math.hypot(...r.map((l,f)=>(a[f]-l)*.5)),spread:3*Math.sqrt(s),empty:o,sortLo:i,sortHi:n}}function qu(e,t,r){let a={...r?.authored,...e},{id:i,prototype:n,position:s=Q0,rotation:o=Y0,scale:l=1,palette:f={},damage:c=null,opacity:d=1,visible:u=!0}=a;if(!em(i)||!t.has(n)||Object.keys(a).some(T=>!Mx.has(T))||!Gu(s,3)||!Gu(o,9)||!Number.isFinite(l)||l<1e-4||l>1e4||!Number.isFinite(d)||d<0||d>1||typeof u!="boolean"||!f||typeof f!="object"||Array.isArray(f))throw new TypeError("Invalid splat instance "+i);let m=[o.slice(0,3),o.slice(3,6),o.slice(6,9)],[g,p,v]=m;if(m.some(T=>Math.abs(yn(T,T)-1)>1e-5)||Math.max(Math.abs(yn(g,p)),Math.abs(yn(g,v)),Math.abs(yn(p,v)))>1e-5||yn([g[1]*p[2]-g[2]*p[1],g[2]*p[0]-g[0]*p[2],g[0]*p[1]-g[1]*p[0]],v)<.99999)throw new RangeError("Instance rotation must be a right-handed row-major orthonormal matrix");let x=Object.entries(f);if(x.length>16||x.some(([T,R])=>!J0.test(T)||typeof R!="string"||!J0.test(R))||new Set(x.map(([T])=>Uu(T))).size!==x.length)throw new TypeError("Instance palette needs up to 16 distinct #RRGGBB replacements");if(c!==null&&(!Gu(c?.center,3)||!Number.isFinite(c.radius)||c.radius<=0||c.radius>1e6))throw new TypeError("Instance damage needs a local XYZ center and positive radius");let b=t.get(n),y=Object.freeze({id:i,prototype:n,position:Object.freeze(s.slice()),rotation:Object.freeze(o.slice()),scale:l,palette:Object.freeze({...f}),opacity:d,visible:u,damage:c&&Object.freeze({center:Object.freeze(c.center.slice()),radius:c.radius})}),_=Float32Array.from(s),A=Float32Array.from(o,T=>T*l),w=o.every((T,R)=>T===Y0[R]),k=[yn(A.subarray(0,3),b.center)+_[0],yn(A.subarray(3,6),b.center)+_[1],yn(A.subarray(6,9),b.center)+_[2]];return{authored:y,asset:b,at:_,matrix:A,center:k,diagonal:w,extent:b.extent*l*1.00002,spread:b.spread*l*1.00002,swatches:x.map(([T,R])=>[Uu(T),Uu(R)]),mask:c&&Float32Array.from([...c.center,c.radius**2])}}function Cx(e){if(!e.some(o=>o.splatFootprints))return;let t=[],r=new Map,a=e.reduce((o,l)=>o+l.count,0),i=new Uint16Array(a),n=e.some(o=>o.splatFootprints?.frames)?new Float32Array(a*6):void 0,s=0;for(let o of e){let l=o.splatFootprints;if(l){let f=l.styles.map(c=>{let d=JSON.stringify(c);if(!r.has(d)){if(t.length>=64)throw new RangeError("Instances exceed 64 footprint styles");r.set(d,t.push(c))}return r.get(d)});for(let c=0;c<o.count;c++){let d=l.indices[c]??0;i[s+c]=d?f[d-1]:0}l.frames&&n.set(l.frames,s*6)}s+=o.count}return Object.freeze({version:1,styles:Object.freeze(t),indices:i,...n&&{frames:n}})}function Dx(e,t){let r=[e,...t.rows.map(c=>c.asset)];if(!r.some(c=>c.engraving))return;let a=r.reduce((c,d)=>c+d.count,0),i=[],n=new Map,s=new Uint16Array(a),o=new Float32Array(a*3),l=new Float32Array(a*6),f=0;for(let c of r){let d=c.engraving;if(d){let u=d.styles.map(m=>{let g=JSON.stringify(m);if(!n.has(g)){if(i.length>=16)throw new RangeError("Instances exceed 16 engraving styles");n.set(g,i.push(m))}return n.get(g)});d.indices.forEach((m,g)=>s[f+g]=m?u[m-1]:0),o.set(d.anchors,f*3),l.set(d.restFrames,f*6)}f+=c.count}return{version:1,styles:i,indices:s,anchors:o,restFrames:l}}function Ia(e){let t=Z0.get(e);if(!t)throw new TypeError("Expected instances from createSplatInstances");return t}function tm(e,t){if(!e||typeof e!="object"||Array.isArray(e)||!Array.isArray(t)||t.length>65535)throw new TypeError("Expected prototype table and authored instance array");let r=new Map,a=new Map,i=0;for(let[d,u]of Object.entries(e)){if(!em(d)||!(u?.data instanceof Float32Array)||!Number.isSafeInteger(u.count)||u.count<=0||u.count>Wi||u.count*16>u.data.length||u.moving?.length||u.back?.length||u.anim||u.fine||u.pix||u.surfaceData||u.paintCorrections||u.effectParticles?.length||u.sortRanges?.length)throw new TypeError("Expected a stationary baked splat prototype for "+d);let m=a.get(u);if(!m){let g=u.data.slice(0,u.count*16),p=u.materialPixelStyles;if(p!=null&&(!(p instanceof Float32Array)||p.length<u.count*4))throw new TypeError("Instance material pixel styles are shorter than their prototype");if(u.opticalSplats!=null&&(!(u.opticalSplats instanceof Float32Array)||u.opticalSplats.length!==u.count*12))throw new TypeError("Instance optical materials must match the prototype splat count");if(m={offset:i,count:u.count,data:g,engraving:u.engraving&&{...u.engraving,indices:u.engraving.indices.slice(),anchors:u.engraving.anchors.slice(),restFrames:u.engraving.restFrames.slice()},opticalSplats:u.opticalSplats?.slice(0,u.count*12),splatFootprints:u.splatFootprints&&{version:1,styles:u.splatFootprints.styles.map(v=>JSON.parse(JSON.stringify(v))),indices:u.splatFootprints.indices.slice(),...u.splatFootprints.frames&&{frames:u.splatFootprints.frames.slice()}},normals:u.renderMetadata?.normals?.slice(0,u.count*3),materialPixelStyles:p?.slice(0,u.count*4),...Px(g,u.count)},i+=m.count,i>Wi)throw new RangeError("Too many shared splats");a.set(u,m)}r.set(d,m)}let n=new Map,s=[],o=0;for(let d of t){if(!d||typeof d!="object"||Array.isArray(d))throw new TypeError("Expected an authored splat instance");let u=qu(d,r);if(n.has(u.authored.id))throw new TypeError("Duplicate splat instance "+u.authored.id);if(n.set(u.authored.id,s.length),s.push({...u,start:o,index:s.length}),o+=u.asset.count,o>Wi)throw new RangeError("Too many logical splats")}let l={rows:s,assets:[...a.values()],count:o,sharedCount:i,revision:0,orderRevision:0,hasOpticalSplats:s.some(d=>d.asset.opticalSplats),hasSplatFootprints:s.some(d=>d.asset.splatFootprints),hasMaterialPixelStyles:s.some(d=>d.asset.materialPixelStyles)};function f(d,u){let m=s[d];return u.start=m.start,u.index=m.index,u.version=++l.revision,(u.authored.visible!==m.authored.visible||!!u.authored.opacity!=!!m.authored.opacity||u.at.some((g,p)=>g!==m.at[p])||u.matrix.some((g,p)=>g!==m.matrix[p]))&&l.orderRevision++,s[d]=u,u.authored}let c=Object.freeze({count:t.length,splats:o,sharedSplats:i,get(d){return s[n.get(d)]?.authored},update(d,u){let m=n.get(d),g=s[m];if(!g||!u||typeof u!="object"||Array.isArray(u)||Object.hasOwn(u,"id")||Object.hasOwn(u,"prototype"))throw new TypeError("Updates need an existing instance and editable placement fields");return f(m,qu(u,r,g))},updateTransforms(d){if(!Array.isArray(d)||d.length>s.length)throw new TypeError("Expected a bounded list of instance transforms");let u=new Set,m=[];for(let g of d){let p=n.get(g?.id);if(p===void 0||u.has(p))throw new TypeError("Instance transforms need distinct existing IDs");u.add(p);let v=s[p],x={};for(let b of["position","rotation","scale"]){if(!Object.hasOwn(g,b)||g[b]===void 0||g[b]===v.authored[b])continue;let y=g[b],_=v.authored[b];Array.isArray(_)&&Array.isArray(y)&&y.length===_.length&&_.every((A,w)=>A===y[w])||(x[b]=y)}Object.keys(x).length&&m.push([p,qu(x,r,v)])}for(let[g,p]of m)f(g,p);return m.length},owner(d,u=0){let m=d-u;if(!Number.isSafeInteger(d)||!Number.isSafeInteger(u)||u<0||m<0||m>=o)return;let g=0,p=s.length;for(;g+1<p;){let b=g+p>>>1;s[b].start<=m?g=b:p=b}let{start:v,authored:x}=s[g];return{id:x.id,prototype:x.prototype,splat:m-v}},flatten(d){return Ix(d,l)}});return Z0.set(c,l),c}function Wu(e,t,r){let{asset:a,matrix:i,at:n,authored:s,swatches:o,mask:l,diagonal:f}=t,{opacity:c,visible:d}=s,u=new Map(o);for(let m=0,g=r*16;m<a.count*16;m+=16,g+=16){let p=a.data,v=p[m],x=p[m+1],b=p[m+2],y=v-l?.[0],_=x-l?.[1],A=b-l?.[2];e[g]=i[0]*v+i[1]*x+i[2]*b+n[0],e[g+1]=i[3]*v+i[4]*x+i[5]*b+n[1],e[g+2]=i[6]*v+i[7]*x+i[8]*b+n[2],e[g+3]=!d||x<-30||l&&y*y+_*_+A*A<=l[3]?0:p[m+3]*c;let w=p[m+4],k=p[m+5],T=p[m+6],R=p[m+8],h=p[m+9],E=p[m+10];if(f){let F=i[0]*i[0];e[g+4]=w*F,e[g+5]=k*F,e[g+6]=T*F,e[g+8]=R*F,e[g+9]=h*F,e[g+10]=E*F}else for(let F=0;F<3;F++){let B=F*3,z=i[B]*w+i[B+1]*k+i[B+2]*T,M=i[B]*k+i[B+1]*R+i[B+2]*h,S=i[B]*T+i[B+1]*h+i[B+2]*E;for(let I=F;I<3;I++){let D=F===0?4+I:F===1?7+I:10,L=I*3;e[g+D]=z*i[L]+M*i[L+1]+S*i[L+2]}}e[g+7]=u.get(p[m+7])??p[m+7],e[g+11]=p[m+11]}}function Vu(e,t,r){let a=t.asset.materialPixelStyles;if(!e||!a||(r*=4,e.set(a,r),!t.swatches.length))return;let i=new Map(t.swatches);for(let n=r+2;n<r+a.length;n+=4)e[n]=i.get(e[n])??e[n],e[n+1]=i.get(e[n+1])??e[n+1]}function $u(e,{asset:t,authored:{rotation:r}},a){if(!(!e||!t.normals))for(let i=0,n=a*3;i+2<t.normals.length;i+=3,n+=3){let s=t.normals[i],o=t.normals[i+1],l=t.normals[i+2];for(let f=0;f<3;f++){let c=f*3;e[n+f]=r[c]*s+r[c+1]*o+r[c+2]*l}}}function Ku(e,t){return Cx([e,...t.rows.map(({asset:r,matrix:a})=>{let i=r.splatFootprints;if(!i?.frames)return r;let n=i.frames.slice();for(let s=0;s<n.length;s+=3){let o=n[s],l=n[s+1],f=n[s+2];for(let c=0;c<3;c++)n[s+c]=a[c*3]*o+a[c*3+1]*l+a[c*3+2]*f}return{...r,splatFootprints:{...i,frames:n}}})])}function Ix(e,t){Xu(e.count,t);let r=e.count+t.count,a=new Float32Array(r*16);a.set(e.data.subarray(0,e.count*16));for(let m of t.rows)Wu(a,m,e.count+m.start);let i=e.renderMetadata??{},n=[...i.objects??[null]],s=[...i.targets??[null]],o=new Uint32Array(r),l=new Uint32Array(r);i.objectIds&&o.set(i.objectIds.subarray(0,e.count)),i.targetIds&&l.set(i.targetIds.subarray(0,e.count));for(let m of t.rows){let{id:g}=m.authored,p=e.count+m.start,v=p+m.asset.count;o.fill(n.push(g)-1,p,v),l.fill(s.push({entity:g})-1,p,v)}let f={...i,objects:n,targets:s,objectIds:o,targetIds:l};if(i.normals||t.assets.some(m=>m.normals)){let m=f.normals=new Float32Array(r*3);i.normals&&m.set(i.normals.subarray(0,e.count*3));for(let g of t.rows)$u(m,g,e.count+g.start)}let c={...e,count:r,data:a,renderMetadata:f},d=Dx(e,t);d&&(c.engraving=d);let u=Ku(e,t);if(u&&(c.splatFootprints=u),e.opticalSplats||t.hasOpticalSplats){let m=c.opticalSplats=new Float32Array(r*12);e.opticalSplats&&m.set(e.opticalSplats.subarray(0,e.count*12));for(let g of t.rows)g.asset.opticalSplats&&m.set(g.asset.opticalSplats,(e.count+g.start)*12)}if(e.materialPixelStyles||t.hasMaterialPixelStyles){let m=c.materialPixelStyles=new Float32Array(r*4);e.materialPixelStyles&&m.set(e.materialPixelStyles.subarray(0,e.count*4));for(let g of t.rows)Vu(m,g,e.count+g.start)}for(let[m,g]of[["fine",12],["pix",8]])e[m]&&(c[m]=new Float32Array(r*g),c[m].set(e[m].subarray(0,e.count*g)));return c}function Xu(e,t){if(e+t.count>Wi||e+t.sharedCount>Wi)throw new RangeError("Instances exceed the 24-bit splat address space")}var _n=512,am=256,Hu=64,Bx=am*4/Hu;function Lx(e,t,r,a,i,n,s){let{authored:o,asset:l,center:f,extent:c,spread:d}=e;if(!o.visible||!o.opacity||l.empty)return!1;let[u,m,g]=f,p=t.view,v=.001+1e-6*(Math.abs(u)+Math.abs(m)+Math.abs(g)),x=-(p[2]*u+p[6]*m+p[10]*g+p[14]),b=c+v;if(x+b<t.clipNear)return!1;let y=Math.abs(p[0]*u+p[4]*m+p[8]*g+p[12]),_=Math.abs(p[1]*u+p[5]*m+p[9]*g+p[13]),A=d*Math.abs(s);return t.ortho?y<=r+i+b+A&&_<=a+n+b+A:y<=(r+i)*(x+b)+b+A*Math.hypot(1,1.3*r)&&_<=(a+n)*(x+b)+b+A*Math.hypot(1,1.3*a)}function rm(e,{index:t,start:r,asset:a,matrix:i,at:n,authored:s,swatches:o,diagonal:l,mask:f}){let c=(t+1)*Hu;for(let d=0;d<3;d++){let u=d*3;e.set([i[u],i[u+1],i[u+2],n[d]],c+d*4)}e.set([a.offset-r,o.length,s.opacity,+l+2*!!f],c+12),l&&e.set([n[0],n[1],n[2],i[0]],c+52),f&&e.set(f,c+16);for(let d=0;d<o.length;d++)e.set(o[d],c+20+d*2)}function nm(e,t,r,a,i){let n=t.tangent*t.aspect,s=t.tangent,o=6*n/r,l=6*s/a;return e.rows.filter(f=>Lx(f,t,n,s,o,l,i))}function im(e,t){return t??Array.from({length:Math.ceil(e.count/_n)},(r,a)=>a)}function Vi(){let e,t,r,a,i,n,s,o,l,f,c,d,u,m;return function(p,v,x){let b=Ia(v);if(p!==e||v!==t||p.data!==i||p.count!==n||p.fine!==s||p.pix!==o||p.renderMetadata!==l||p.materialPixelStyles!==f||p.opticalSplats!==c||p.splatFootprints!==d||p.engraving!==u){r=v.flatten(p);let{data:A,count:w,fine:k,pix:T,renderMetadata:R,materialPixelStyles:h,opticalSplats:E,splatFootprints:F,engraving:B}=r;return m={data:A,count:w,fine:k,pix:T,renderMetadata:R,materialPixelStyles:h,opticalSplats:E,splatFootprints:F,engraving:B},e=p,t=v,i=p.data,n=p.count,s=p.fine,o=p.pix,l=p.renderMetadata,f=p.materialPixelStyles,c=p.opticalSplats,d=p.splatFootprints,u=p.engraving,a=b.revision,{world:r}}Object.assign(r,p,m);let y=im(p,x),_=new Set(y);for(let A of y){let w=A*_n*16,k=Math.min(w+_n*16,p.count*16);r.data.set(p.data.subarray(w,k),w),c&&r.opticalSplats.set(c.subarray(w/16*12,k/16*12),w/16*12);let T=p.renderMetadata?.normals;T&&r.renderMetadata.normals.set(T.subarray(w/16*3,k/16*3),w/16*3)}if(a!==b.revision){b.rows.some(A=>A.asset.splatFootprints?.frames)&&(m.splatFootprints=r.splatFootprints=Ku(p,b));for(let A of b.rows){if(!(A.version>a))continue;let w=p.count+A.start;Wu(r.data,A,w),Vu(r.materialPixelStyles,A,w),$u(r.renderMetadata.normals,A,w);let k=Math.ceil((w+A.asset.count)/_n);for(let T=Math.floor(w/_n);T<k;T++)_.add(T)}a=b.revision}return{world:r,changedRows:[..._]}}}function om(e,t,r){let a=e(am,15,r),i,n,s,o,l,f,c;return{bind(d,u,m,g,p=u.data){let v=Ia(d),x=i!==d||l!==u||f!==u.data||c!==u.count;if(x){let y=(u.count+v.sharedCount)*16;if(Math.ceil(y/(_n*16))>r)throw new RangeError("Shared splat geometry exceeds the WebGL texture size limit");n=new Float32Array(y),n.set(p.subarray(0,u.count*16));for(let _ of v.assets)n.set(_.data,(u.count+_.offset)*16)}let b=im(u,m);if(!x)for(let y of b){let _=y*_n*16;n.set(p.subarray(_,Math.min(_+_n*16,u.count*16)),_)}if(t.upload(n,n.length,x||g?void 0:b),i!==d){s=new Float32Array((v.rows.length+1)*Hu);for(let y of v.rows)rm(s,y);a.upload(s)}else if(o!==v.revision){let y=new Set;for(let _ of v.rows)_.version>o&&(rm(s,_),y.add(Math.floor((_.index+1)/Bx)));a.upload(s,s.length,[...y])}else a.bind();return i=d,l=u,f=u.data,c=u.count,o=v.revision,v}}}var Ox=["red","green","blue","luminance","alpha"],sm=(e,t)=>e[0]*t[0]+e[1]*t[1]+e[2]*t[2];function cm(e,t,r){let a=[],i=[],n=0;for(let{maskSource:c}of e){if(!c){a.push(null);continue}let[d,u]=c.range??[0,1],m=[c.type==="axis"?1:2,+(c.space!=="world"),["linear","smooth","step"].indexOf(c.interpolation??"smooth"),+!!c.invert];if(c.type==="axis"){let{direction:F,offset:B}=t.axis(c);a.push([...m,...F,B,d,1/(u-d)]);continue}let{x:g,z:p,origin:v}=t.plane(c.projection),[x,b]=c.scale??[1,1],[y,_]=c.offset??[0,0],{width:A,height:w,frames:k,fps:T=1,channels:R=4,repeat:h=!1,wrap:E=!1}=c.raster;a.push([...m,...g.map(F=>F/x),(-sm(g,v)-y)/x,d,1/(u-d),n,+E,...p.map(F=>F/b),(-sm(p,v)-_)/b,A,w,k.length,T,+h]),n+=A*w*k.length,i.push({frames:k,channels:R,channel:Ox.indexOf(c.channel??"alpha")})}if(!n)return{rows:a};let s=Math.min(r,1024),o=Math.ceil(n/s);if(o>r||n>2**22)throw new RangeError("WebGL look mask textures exceed their atlas budget");let l=new Float32Array(s*o),f=0;for(let{frames:c,channels:d,channel:u}of i)for(let m of c)for(let g=0;g<m.length;g+=d){let p=d===4?m[g+3]/255:1,v=u===4?1:u===3?(.3*m[g]+.55*m[g+1]+.15*m[g+2])/255:m[g+u]/255;l[f++]=v*p}return{rows:a,texture:{width:s,height:o,values:l}}}var jx=["South","East","West","North","LeftBumper","RightBumper","LeftTrigger","RightTrigger","Back","Start","LeftStick","RightStick","DPadUp","DPadDown","DPadLeft","DPadRight","Home"],Nx=["LeftX","LeftY","RightX","RightY"],Gx=["Left","Middle","Right","Back","Forward"],Ux={0:"Tip",2:"Barrel",5:"Eraser"},qx=[1,4,2,8,16,32],fm=["Alt","Control","Meta","Shift"],Yu=new WeakSet,Zu=e=>Math.min(1,Math.max(-1,e)),Qn=Object.freeze([]),lm='input,textarea,select,button,a[href],[contenteditable]:not([contenteditable="false"]),[role="textbox"]';function Ju(e){return fm.filter(t=>e[t==="Control"?"ctrlKey":t.toLowerCase()+"Key"])}function um(e,t){return fm.filter(r=>e.includes(r)&&t!=="key:"+r+"Left"&&t!=="key:"+r+"Right")}function Ac(e,t){for(let[r,a]of e)Math.abs(a)>Math.abs(t[r])&&(t[r]=a)}function Wx(e){let t=e.mapping==="standard",r=new Map;return Array.from(e.buttons??[]).slice(0,64).forEach((a,i)=>{let n=Number.isFinite(a?.value)?a.value:a?.pressed?1:0;r.set("pad:"+(t&&jx[i]||"Button"+i),Math.max(0,Math.min(1,n)))}),Array.from(e.axes??[]).slice(0,32).forEach((a,i)=>{r.set("pad:"+(t&&Nx[i]||"Axis"+i),Number.isFinite(a)?Zu(a):0)}),r}function wn(e,{toolkit:t,contexts:r,context:a,onAction:i,onPointer:n,onFocus:s,focusOnPointer:o=!0,tabStop:l=!0,motionScale:f=96,readGamepads:c}={}){let d=(t?.KIT??t)?.procedural?.inputActions?.compile,u=e?.ownerDocument,m=u?.defaultView;if(typeof d!="function"||!m||typeof e.focus!="function"||Yu.has(e)||[i,n,s,c].some(G=>G!==void 0&&typeof G!="function")||typeof o!="boolean"||typeof l!="boolean"||!Number.isFinite(f)||f<=0)throw new TypeError("Viewer input needs an available DOM surface, action toolkit, and valid options");let g=d(r),p=a??Object.keys(g.profile)[0],v={...g.sample(p,Qn)},x=!1,b=!0,y=!1,_=!1,A=new Set,w=new Map,k=new Map,T=new Map,R=new Set,h=new Set,E=[],F=[],B=e.getAttribute("tabindex"),z=l&&B===null&&e.tabIndex<0;z&&e.setAttribute("tabindex","0"),Yu.add(e);function M(G,J,X,re){G.addEventListener(J,X,re),E.push(()=>G.removeEventListener(J,X,re))}function S(G,J,X,re){i?.(Object.freeze({action:G,phase:J,value:X,...re}))}function I(G,J){let X=v;v=G;for(let[re,V]of Object.entries(G)){if(v!==G)break;let Z=X[re]??0;if(V===Z)continue;let H=V===0?"release":Z===0?"press":"change";H==="press"&&R.add(re),H==="release"&&h.add(re),S(re,H,V,J)}}function D(G){let J={...g.sample(p,Qn)};for(let X of A){let re=g.resolve(p,X,1,um(F,X));re&&Ac([[re.action,re.value]],J)}for(let{binding:X}of w.values())X&&Ac([[X.action,X.value]],J);for(let{levels:X}of k.values())Ac(X,J);I(J,G)}function L(G){e.hasPointerCapture?.(G.id)&&e.releasePointerCapture(G.id)}function P(G,J,X,re=[0,0]){n?.(Object.freeze({phase:J,id:G.id,device:G.device,action:G.binding?.action??null,input:G.input,point:Object.freeze(G.point.slice()),delta:Object.freeze(re),event:X}))}function j(){A.clear(),F=[],k.clear(),T.clear(),R.clear();let G=[...w.values()];w.clear(),I({...g.sample(p,Qn)},{device:"focus"});for(let J of G)L(J),P(J,"cancel")}function U(){let G;try{G=c?c():m.navigator.getGamepads?.()}catch{G=Qn}let J=new Set;for(let[X,re]of Array.from(G??Qn).slice(0,16).entries()){if(!re||re.connected===!1)continue;J.add(X);let V=re.id+"\0"+re.mapping,Z=k.get(X),H=Wx(re),Q=Z?.identity===V?Z.blocked:new Set([...H].filter(([,ge])=>Math.abs(ge)>.12).map(([ge])=>ge)),Se=[];for(let[ge,xe]of H){if(Q.has(ge)){Math.abs(xe)<=.12&&Q.delete(ge);continue}let ye=g.resolve(p,ge,xe);ye&&Se.push([ye.action,ye.value])}k.set(X,{identity:V,blocked:Q,levels:Se})}for(let X of k.keys())J.has(X)||k.delete(X);D({device:"gamepad"})}function O(){let G=!y&&b&&!_&&u.visibilityState!=="hidden"&&(u.hasFocus?.()??!0)&&e.getRootNode().activeElement===e&&!e.matches?.(lm)&&!e.isContentEditable;return G!==x&&(x=G,G?U():j(),s?.(x)),x}function q(G){let J=G.composedPath?.()[0]??G.target;return J===e&&!J.closest?.(lm)&&!J.isContentEditable}function W(){return y||!b?!1:(e.focus({preventScroll:!0}),O())}function Y(G,J){if(!O()||!q(G)||G.defaultPrevented||G.isComposing||!G.code||G.code==="Tab"||!/^\w[\w-]{0,47}$/.test(G.code))return;let X="key:"+G.code;if(J&&G.repeat&&!A.has(X))return;F=Ju(G);let re=g.resolve(p,X,1,um(F,X)),V=A.has(X);J?A.add(X):A.delete(X);let Z={device:"keyboard",input:X,event:G};D(Z),J&&G.repeat&&re?.value&&S(re.action,"repeat",re.value,Z),re?.value&&(J||V)&&G.preventDefault()}function K(G){let J=e.getBoundingClientRect();return[G.clientX-J.left,G.clientY-J.top]}function ae(G){if(!b||G.defaultPrevented||!q(G)||w.has(G.pointerId)||w.size>=16||(o&&!O()&&W(),!O()))return;let J=G.pointerType==="touch"?"touch":G.pointerType==="pen"?"pen":"mouse",X=J==="touch"?"Contact":J==="pen"?Ux[G.button]:Gx[G.button],re=Ju(G),V=X&&J+":"+X,Z=V?g.resolve(p,V,1,re):null,H=["X","Y"].some(Se=>g.resolve(p,J+":Drag"+Se,1,re)?.value);if(!Z?.value&&!H)return;let Q={id:G.pointerId,device:J,input:V,binding:Z,chord:re,button:G.button,point:K(G)};w.set(Q.id,Q);try{e.setPointerCapture?.(Q.id)}catch{}G.preventDefault(),D({device:J,input:V,event:G}),w.has(Q.id)&&P(Q,"start",G)}function te(G,J,X,re){if(!Number.isFinite(J)||!J||!g.resolve(p,G,1,X)?.value)return!1;let V=G+" "+X.join("+"),Z=(T.get(V)?.value??0)+J;T.set(V,{input:G,value:Z,chord:X});let H=g.resolve(p,G,Zu(J/f),X);return H.value&&S(H.action,"pulse",H.value,{...re,input:G}),!0}function pe(G){if(!O())return;let J=w.get(G.pointerId);if(!J)return;if(J.device!=="touch"&&G.isTrusted&&!(G.buttons&qx[J.button])){oe(G,"end");return}let X=K(G),re=[X[0]-J.point[0],X[1]-J.point[1]];J.point=X;let V={device:J.device,event:G};te(J.device+":DragX",re[0],J.chord,V),te(J.device+":DragY",re[1],J.chord,V),w.has(J.id)&&P(J,"move",G,re),G.preventDefault()}function oe(G,J){let X=w.get(G.pointerId);X&&(w.delete(X.id),J==="end"&&(X.point=K(G)),L(X),D({device:X.device,input:X.input,event:G}),P(X,J,G))}function $(G){if(G.defaultPrevented||!q(G)||!O())return;let J=G.deltaMode===1?16:G.deltaMode===2?e.clientHeight:1,X=Ju(G),re={device:"wheel",event:G},V=te("wheel:X",G.deltaX*J,X,re),Z=te("wheel:Y",G.deltaY*J,X,re);(V||Z)&&G.preventDefault()}function ne(G,J=p){if(y)throw new Error("Viewer input is disposed");let X=d(G);return X.sample(J,Qn),j(),g=X,p=J,v={...g.sample(p,Qn)},O()&&U(),g.profile}for(let[G,J]of Object.entries({focus:O,blur:O,keydown:X=>Y(X,!0),keyup:X=>Y(X,!1),pointerdown:ae,pointermove:pe,pointerup:X=>oe(X,"end"),pointercancel:X=>oe(X,"cancel"),lostpointercapture:X=>oe(X,"cancel")}))M(e,G,J);return M(e,"wheel",$,{passive:!1}),M(u,"visibilitychange",O),M(m,"blur",()=>{_=!0,O()}),M(m,"focus",()=>{_=!1,O()}),M(m,"gamepaddisconnected",()=>{O()&&U()}),Object.freeze({get focused(){return O()},get context(){return p},profile:()=>g.profile,focus:W,setProfile:ne,setContext(G){G!==p&&ne(g.profile,G)},setBindings(G,J,X){let re=g.profile;if(!Object.hasOwn(re,G)||!Object.hasOwn(re[G],J))throw new TypeError("Unknown viewer input context or action");return ne({...re,[G]:{...re[G],[J]:X}})},setEnabled(G){if(typeof G!="boolean")throw new TypeError("Viewer input enabled state must be Boolean");b=G,O()},poll(){O()&&U();let G={...v};for(let{input:X,value:re,chord:V}of T.values()){let Z=g.resolve(p,X,Zu(re/f),V);Z&&Ac([[Z.action,Z.value]],G)}let J=Object.freeze({context:p,focused:x,values:Object.freeze(G),pressed:Object.freeze([...R]),released:Object.freeze([...h])});return R.clear(),h.clear(),T.clear(),J},dispose(){if(!y){y=!0;for(let G of E)G();Yu.delete(e),z&&e.getAttribute("tabindex")==="0"&&e.removeAttribute("tabindex"),x&&(x=!1,j(),s?.(!1))}}})}var vt=new Float32Array(4),Vx=new Float32Array(0),dm=Symbol("reconstruction source"),Qu=Symbol("portal depth"),Rc=Symbol("reflection plane"),bm=2;function gm(e,t,r,a){let i=e.KIT?.reconstruction;if(!i)throw new Error("World reconstruction needs the Ink Studio KIT");return i.frame(t,r.time??t.lookSnapshot?.time??0,a)}var Qa=e=>[(e>>16&255)/255,(e>>8&255)/255,(e&255)/255];function pm(e,t=_r){let r=new Float32Array(t*3);for(let a=0;a<Math.min(t,e.length);a++)r.set(Qa(e[a]),a*3);return r}function $x(e,t){let r=new Float32Array(16);for(let a=0;a<4;a++)for(let i=0;i<4;i++){let n=0;for(let s=0;s<4;s++)n+=e[s*4+i]*t[a*4+s];r[a*4+i]=n}return r}function ef(e,t){return new Float32Array([e[0],e[4],e[8],0,e[1],e[5],e[9],0,e[2],e[6],e[10],0,...t,1])}function hm({origin:e,normal:[t,r,a]}){return[t,r,a,-(t*e[0]+r*e[1]+a*e[2])]}function mm([e,t,r,a],{view:i,eye:n}){return[i[0]*e+i[4]*t+i[8]*r,i[1]*e+i[5]*t+i[9]*r,i[2]*e+i[6]*t+i[10]*r,e*n[0]+t*n[1]+r*n[2]+a]}function Kx(e,t){let r=e.gpu(t),a=Float32Array.from(r.lens),i=Array.from(a,(o,l)=>Array.from(r.ramps.slice(l*8,l*8+(Math.round(o)&15)),Math.round)),n=i.map((o,l)=>l),s=o=>{for(;n[o]!==o;)o=n[o];return o};for(let o=0;o<a.length;o++)for(let l=o+1;l<a.length;l++){let f=0;for(let c of i[o])i[l].includes(c)&&f++;f>=2&&(n[s(l)]=s(o))}return a.forEach((o,l)=>{a[l]=(Math.round(o)&31)+s(l)*32}),{...r,lens:a}}function tf(e){return e.replaceAll("u_pixOn > 0.5","false").replaceAll("u_ao > 0.0","false").replaceAll("u_toneOn > 0.5","false").replaceAll("u_remapLine > 0","false").replaceAll("u_grade > 0.5","false").replace("if (u_gk <= 0.0) return c;","return c;")}function Nr(e,t){return e?.length===t.length&&t.every((r,a)=>r===e[a])}function vm(e,t,{specialize:r,reuseOrder:a,simpleOnly:i}){let n=sr(e),s=t.KIT?.procedural?.sampleCoverage,o=t.ContributionRules??t.KIT?.procedural?.contributionRules,l=t.StableDetail??t.KIT?.stableDetail,f=t.KIT?.cutaway,c;try{let gd=function(C){return hl[C]??(hl[C]={transparency:new WeakMap,afterimages:ys?.history(),clusters:ho?.history()})},Cd=function(C,N,se,ce,le,ze,Ee,we,be,Je,Ie,qe,at,pt,he,rt,ft,Ze){let _t=rt?.hasFar?rt:null,bt=$t=>!ft?.[$t]&&(!he||he.keep[$t])&&!te?.hidden(_t?.codes[$t]);function He($t,ha){if(!he&&!_t&&!ft)return $t;if(!ha)return $t.filter(bt);let Dr=0,Va=new Int32Array($t.length);for(let dr=0;dr<$t.length;dr+=2)bt($t[dr])&&(Va[Dr++]=$t[dr],Va[Dr++]=$t[dr+1]);return Va.subarray(0,Dr)}let ht=N.time??C.lookSnapshot?.time??0,fr=Je&&Ht?.source===qe&&Ht.histories===Ie&&ht<Ht.sceneTime,It=Ie.get(qe);if(!Je||N.order?Ie.delete(qe):(It||Ie.set(qe,It=ll.history()),(N.resetTransparency||fr)&&It.reset()),N.order){c.setOrder(He(N.order,!1)),Ht=null;return}let Ye=C.moving??[],$r=C.back??[],Ln=a&&!C.anim?.bones?.length,nt=Ye.length?[ce,...at,...pt]:[],bo=ze?[Ee,we,be,se.tangent,se.clipNear,+se.ortho]:[];if(Ln&&!le&&(N.changedRows?.length===0||ze&&!C.count&&!N.changedRows)&&!N.resetTransparency&&!fr&&Ht?.tolerance===Je&&Nr(Ht.clock,nt)&&(!Je||Ht.histories===Ie)&&Ht.quality===he&&Ht.far===_t&&Ht.rasterRows===Ze&&(Ht.curveRows===ft||ft&&Nr(Ht.curveRows,ft))&&Ht.revision===ze?.orderRevision&&Nr(Ht.viewport,bo)&&Nr(Ht.view,se.view)&&Nr(Ht.moving,Ye)&&Nr(Ht.back,$r)){Ht.sceneTime=ht;return}let On=ze&&nm(ze,se,Ee,we,be),un=Je&&$r.length?new Set($r):null,{data:Ma,opticalSplats:Pa}=C,jn=Je?($t,ha)=>It.sort($t,{data:qe.data,layout:N.instances,view:se.view,time:ht,tolerance:Je,depthAt:Dr=>ha[Dr],transparentAt:Dr=>ll.isTransparent(Ma,Dr,Ma[Dr*16+3],Pa?.[Dr*12+3],un)}):void 0,Nn=Zb(C,se.view,ce,On,ze?.rows,jn,at,pt,se.ortho?void 0:se.eye,Ze);c.setOrder(He(Nn,!!ze),!!ze),Ht=Ln?{view:se.view,moving:Int32Array.from(Ye),back:Int32Array.from($r),clock:nt,tolerance:Je,sceneTime:ht,source:qe,histories:Ie,revision:ze?.orderRevision,viewport:bo,quality:he,far:_t,curveRows:ft,rasterRows:Ze}:null},Dd=function(C,N){if(!N?.affectsCleanup&&!N?.fineOff)return null;let se=C.look.detailBudgets,ce=Cn.get(C);if(ce?.definition===se&&ce.count===C.count&&ce.metadata===C.renderMetadata&&ce.tiles===C.fine)return ce;let le=N.bind(C),ze=N.affectsCleanup&&Float32Array.from({length:C.count},(be,Je)=>N.flags(le(Je))),Ee=C.fine;if(Ee&&N.fineOff)for(let be=0;be<C.count;be++){let Je=be*12+11;Ee[Je]&&le(be)?.fine===!1&&(Ee===C.fine&&(Ee=Ee.slice()),Ee[Je]=0)}let we={definition:se,count:C.count,metadata:C.renderMetadata,tiles:C.fine,fine:Ee,flags:ze&&ze.some(Boolean)?ze:null};return Cn.set(C,we),we},Id=function(C,N,se,ce,le){if(!se?.rows)return null;let ze=Dn.get(C);if(N.changedRows?.length===0&&ze?.key===ce&&ze.data===C.data&&ze.metadata===C.renderMetadata&&ze.count===C.count&&ze.particleStart===le)return ze.selection;let Ee=Fn.planRows(C,se,{particleStart:le,silhouette:N.silhouetteProtection});return Dn.set(C,{key:ce,data:C.data,metadata:C.renderMetadata,count:C.count,particleStart:le,selection:Ee}),Ee},Bd=function(C,N,se,ce){let le=C.materialPixelStyles,ze=$e;if(!ze||ze.group!==N||ze.source!==le||ze.count!==C.count){let we=le;if(se){we=new Float32Array((C.count+se.sharedCount)*4),le&&we.set(le.subarray(0,C.count*4));for(let be of se.assets)be.materialPixelStyles&&we.set(be.materialPixelStyles,(C.count+be.offset)*4)}$e={group:N,source:le,rows:we,count:C.count},ln.upload(we,(C.count+(se?.sharedCount??0))*4)}else if(ce?.length&&le){if(se)for(let we of ce){let be=we*512*4,Je=Math.min(be+512*4,C.count*4);ze.rows.set(le.subarray(be,Je),be)}ln.upload(ze.rows,(C.count+(se?.sharedCount??0))*4,ce)}else ln.bind()},Ld=function(C){if(r&&!yd&&!C)try{return q??(q=O(tf(U.POST_FS)))}catch(N){if(e.isContextLost())throw N;yd=!0}return xd??(xd=O(U.POST_FS))},Vt=function(C,N,se,ce,le){e.bindFramebuffer(e.FRAMEBUFFER,N),e.viewport(0,0,se,ce),e.bindVertexArray(je),e.useProgram(C.p),C.set(le),e.drawArrays(e.TRIANGLES,0,3)},Od=function(C){if(!C)return null;let N=JSON.stringify(C);return zd!==N&&(Md=t.PixelLook.prepareTone(C,t.KIT?.procedural?.materials?.blueNoise),zd=N),Md},jd=function(C){if(!C)return{u_toneOn:0};if(me(12,Cr),Pd!==C){let N=Math.max(C.stops.length,C.width),se=C.height+1,ce=new Float32Array(N*se*4);C.stops.forEach(([le,ze],Ee)=>ce.set([...Qa(parseInt(ze.slice(1),16)),le],Ee*4));for(let le=0;le<C.height;le++)for(let ze=0;ze<C.width;ze++)ce[((le+1)*N+ze)*4]=C.thresholds[le*C.width+ze];e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,N,se,0,e.RGBA,e.FLOAT,ce),Pd=C}return{u_toneOn:1,u_toneCut:C.cutoff,u_toneAmt:C.amount,u_toneN:C.stops.length,u_toneStops:12,u_toneThSize:[C.width,C.height]}},Nd=function(C,N,se){if(N===void 0||N===!1)return null;let ce=JSON.stringify([N,C.pal,C.paletteRoles,se],(ze,Ee)=>ze!=="frames"||!Array.isArray(Ee)?Ee:(cl.has(Ee)||cl.set(Ee,++Jb),{rasterFrames:cl.get(Ee)}));if(ce===od&&C===sd&&C.renderMetadata===cd&&C.count===ld)return Zr;let le=t.PixelLook.preparePaletteConstraints(N,{palette:C.pal,roles:C.paletteRoles,blueNoise:t.KIT?.procedural?.materials?.blueNoise,skipMasks:se,skipDitherRegions:!0,maskSupported:ze=>!!o?.supportsMask(ze)});if(le){kr??(kr=n.texture()),za??(za=_e(1024,4,de)),io=49+Math.ceil(Math.max(...le.palettes.map(be=>be.ranks.length))/4),oo=io+Math.max(...le.palettes.map(be=>(be.grade?.length??0)/3)),le.masked=le.palettes.some(be=>be.maskSource);let ze=le.masked&&cm(le.palettes,o,de);le.textured=!!ze?.texture,so=oo+(le.masked?6:0),co=so+(le.palettes.some(be=>be.matchId)?48:0),gs=co+Math.max(...le.palettes.map(be=>be.pairs?.length??0));let Ee=gs+2,we=new Float32Array(Ee*4*le.palettes.length);if(le.palettes.forEach((be,Je)=>{let Ie=Je*Ee*4,qe=be.anchor,at=qe?["screen","world","object","view"].indexOf(qe.dither):-1;if(we.set([...qe?.origin??[0,0,0],qe?.spacing??1,at,...be.tuning?.fade??[0,0],0],Ie+gs*4),we.set([be.count,be.packed.length,be.width,be.height],Ie),be.mapOnly||be.swatches.forEach((pt,he)=>we.set(pt,Ie+(he+1)*4)),we[Ie+7]=be.amount,we[Ie+11]=+(be.source==="graded"),we[Ie+15]=be.mapOnly?2:+!!be.grade,we[Ie+19]=be.matchId??0,we[Ie+23]=be.pairs?be.pairs.length+1:0,we[Ie+27]=be.tuning?.scale??1,we[Ie+31]=be.tuning?.screenGain??1,be.reserveAccess?.forEach((pt,he)=>{let rt=be.count+he,ft=Math.floor(rt/24),Ze=1<<rt%24;pt&1&&(we[Ie+(8+ft)*4+3]+=Ze),pt&2&&(we[Ie+(10+ft)*4+3]+=Ze)}),be.pairs?.forEach(({slots:pt,lightness:he},rt)=>we.set([...pt,...he??[-1,1]],Ie+(co+rt)*4)),be.lab?.forEach((pt,he)=>we.set(pt,Ie+(so+he)*4)),we.set(be.ranks,Ie+196),be.grade)for(let pt=0;pt<be.grade.length/3;pt++)we.set(be.grade.subarray(pt*3,pt*3+3),Ie+(io+pt)*4);ze?.rows?.[Je]&&we.set(ze.rows[Je],Ie+oo*4)}),me(8,kr),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,Ee,le.palettes.length,0,e.RGBA,e.FLOAT,we),za.upload(Float32Array.from(le.slots(C))),ze?.texture){let{width:be,height:Je,values:Ie}=ze.texture;xs??(xs=n.texture()),me(14,xs),e.texImage2D(e.TEXTURE_2D,0,e.R32F,be,Je,0,e.RED,e.FLOAT,Ie)}}return od=ce,sd=C,cd=C.renderMetadata,ld=C.count,Zr=le,le},Gd=function(C,N){ol??(ol=_e(1024,10,de));let{data:se,pix:ce,renderMetadata:le,surfaceData:ze,anim:Ee,count:we}=C,be=C.rest??Ee?.base??se,Je=[C,ce,le,ze,be,we],Ie=Nr(sl?.sources,Je),qe=Ie?sl.values:new Float32Array(we*8),at=Ie?be===se?N:[]:void 0,pt=(he,rt)=>{let ft=le?.normals;for(let Ze=he;Ze<rt;Ze++){let _t=Ze*3,bt=Ze*8,He=Ze*16,ht,fr;ce?.[bt]?(ht=ce,fr=bt+3):ft?.[_t]||ft?.[_t+1]||ft?.[_t+2]?(ht=ft,fr=_t):ze?.[bt]&&(ht=ze,fr=bt+1);for(let It=0;It<3;It++)qe[bt+It]=ht?.[fr+It]??0,qe[bt+4+It]=be[He+It]}};if(at===void 0)pt(0,we);else for(let he of at)pt(he*512,Math.min(we,(he+1)*512));ol.upload(qe,qe.length,at),sl={sources:Je,values:qe}},Ud=function(C){if(!C){Ua.bind();return}Bn.length!==C.length&&(Bn=new Float32Array(C.length));for(let N=0;N<C.length;N+=12)for(let se=0;se<3;se++){let ce=N+se*3,le=N+se*4;Bn[le]=C[ce],Bn[le+1]=C[ce+1],Bn[le+2]=C[ce+2],Bn[le+3]=C[N+9+se]}Ua.upload(Bn)},qd=function(C,N){Es=0;let se=N.edgeTable?.(C);if(!se?.any||!N.anchors)return;let{count:ce,data:le,detail:ze,pix:Ee,pats:we}=C,be=C.reconstructionPose?C._anchors:N.anchors({count:ce,data:le,detail:ze,pix:Ee,pats:we});if(!be?.n)return;vl??(vl=n.program(U.SPR_VS,U.SPR_FS)),bl??(bl=ke(1,{depth:!0})),ks??(ks=n.texture()),Ts??(Ts=_e(768,14,de));let Je=new Float32Array(1152*4);for(let Ie=0;Ie<32;Ie++)Je.set(se.per.subarray(Ie*8,Ie*8+8),Ie*48);se.sprites.forEach((Ie,qe)=>{let at=(32+qe)*48;Je.set([Ie.w,Ie.h,Ie.ax,Ie.sink],at),Je.set(Ie.cells.slice(0,44),at+4)}),me(12,ks),e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,12,96,0,e.RGBA,e.FLOAT,Je),Ts.upload(be.data),Es=be.n},Wd=function(C,N,se,ce,le,ze,Ee,we,be){if(!C)return null;if(Aa??(Aa=n.texture()),me(3,Aa),C!==ms||!Yr){let{width:Je,height:Ie,data:qe,uniforms:at}=C.pack();Je===vs&&Ie===Sa?e.texSubImage2D(e.TEXTURE_2D,0,0,0,Je,Ie,e.RGBA,e.FLOAT,qe):(e.texImage2D(e.TEXTURE_2D,0,e.RGBA32F,Je,Ie,0,e.RGBA,e.FLOAT,qe),vs=Je,Sa=Ie),Yr=at,ms=C}return{...Yr,u_waterData:3,u_waterView:N.view,u_waterEye:N.eye,u_arrivalPlane:ce,u_waterCamera:[N.tangent*N.aspect,N.tangent,+N.ortho],u_waterTime:se,u_waterReflections:le?23:0,u_waterReflectionCount:le?.count??0,u_waterReflectionActive:le?.active??vt,u_waterReflectionHeights:le?.heights??vt,u_waterReflectionGrid:le?.grid??[2,1],u_waterReflectionViewport:[ze,Ee],u_waterReflectionDetailOn:we,u_waterProjection:N.projection,u_waterReflectionProxyBase:Yr.u_waterReflectionProxyBase??0,u_waterProxySetback:N.setback??0,u_waterProxyOn:be.reflections!==!1&&be.reflectionProxies!==!1}},Vd=function(C,N){let se=!!C.u_waterAirCount,ce=!!C.u_waterLayered,le=!!C.u_waterAtlas,ze=+se+2*ce+4*le+8*Number(N);return At.has(ze)||At.set(ze,{airPockets:se,layered:ce,atlas:le,sources:j({water:!0,airPockets:se,layered:ce,atlas:le,environment:N})}),At.get(ze)},Yt=function(C,N,se,ce,le,ze,Ee,we){let be,Je,Ie;if(le.surfaceFrame?.depthProxy&&(gi??(gi=L0(e,oe,f?.glsl)),be=gi.prepare(le.surfaceFrame,se,ce)),e.bindFramebuffer(e.FRAMEBUFFER,N.framebuffer),e.viewport(0,0,se,ce),le.u_coverageVotePass)e.clearBufferfv(e.COLOR,0,[0,0,0,1]),e.clearBufferfv(e.COLOR,1,vt),e.disable(e.BLEND);else if(le.u_paintPass||le.u_gaussianMaterialPass)e.clearBufferfv(e.COLOR,0,vt),e.clearBufferfv(e.COLOR,1,vt),e.enable(e.BLEND),e.blendFunc(e.ONE,e.ONE_MINUS_SRC_ALPHA);else if(le.portalForeground){for(let Ze=0;Ze<N.textures.length;Ze++)e.clearBufferfv(e.COLOR,Ze,vt);e.enable(e.BLEND),e.blendFunc(e.ONE,e.ONE_MINUS_SRC_ALPHA)}else if(le.u_idx)e.disable(e.BLEND),le.u_idx===3&&(e.clearBufferfv(e.DEPTH,0,vt),e.enable(e.DEPTH_TEST),e.depthFunc(e.GREATER)),e.clearBufferfv(e.COLOR,0,vt),le.u_idx===1&&N.textures.length>1&&e.clearBufferfv(e.COLOR,1,vt),le.u_idx===1&&N.textures.length>2&&e.clearBufferfv(e.COLOR,2,vt);else{if(we){let Ze=Ee?Ee.skyPrograms??(Ee.skyPrograms=new Map):De,_t=!!le.layeredGlass,bt=+_t+2*!!we.lit;Ze.has(bt)||Ze.set(bt,O(Ee?hc(Ee.airPockets,Ee.layered,Ee.atlas,!0,_t,we.lit):g0(_t,we.lit))),e.disable(e.BLEND),Vt(Ze.get(bt),N.framebuffer,se,ce,{...ze,...we.uniforms,u_envViewport:[se,ce],u_waterViewport:[se,ce]})}else{if(ze){let Ze=le.layeredGlass?Ee.glassBackground??(Ee.glassBackground=O(hc(Ee.airPockets,Ee.layered,Ee.atlas,!1,!0))):Ee.background??(Ee.background=O(hc(Ee.airPockets,Ee.layered,Ee.atlas)));e.disable(e.BLEND),Vt(Ze,N.framebuffer,se,ce,{...ze,u_waterViewport:[se,ce],u_waterBackground:le.background.slice(0,3)})}else e.clearBufferfv(e.COLOR,0,le.background),e.clearBufferfv(e.COLOR,1,[1,0,0,1]);if(le.layeredGlass&&!ze){let Ze=N.textures.length-2;e.clearBufferfv(e.COLOR,Ze,le.background),e.clearBufferfv(e.COLOR,Ze+1,[1,1,1,1])}}e.enable(e.BLEND),e.blendFunc(e.ONE,e.ONE_MINUS_SRC_ALPHA)}let qe=le.surfaces,at=le.scaleSurfaces,pt=le.spriteRows,he=!!(qe||at?.some(Boolean)||pt?.length),rt=!le.u_markPass&&!!le.proxy&&Pe.hasGeometry,ft=!!C.footprints&&Q.hasPlanes&&le.u_idx!==3;if(he||rt||ft||le.surfaceFrame?.lighting?.display){let Ze=le.u_splatPaintPass||le.u_coverageVotePass||le.u_gaussianMaterialPass,_t={geometryUpdatesSince:t.SpriteSurface?.geometryUpdatesSince,pbrGLSL:t.KIT?.pbr?.glsl,updatesSince:t.SpriteSurface?.updatesSince??t.KIT?.ecology?.atlasUpdates,cutaway:f?.glsl,projectionPlan:t.SpriteSurface?.projectionPlan,spriteLOD:te?.glsl,samplingPlan:t.SpriteSurface?.samplingPlan,samplingGLSL:t.SpriteSurface?.samplingGLSL,print:Te?.print?.glsl};N.ensureDepth(),e.enable(e.DEPTH_TEST),e.depthFunc(e.LEQUAL),e.depthMask(!0),e.clearBufferfv(e.DEPTH,0,[1]),e.disable(e.BLEND),Ze&&e.colorMask(!1,!1,!1,!1);let bt={...le.surfaceFrame,water:ze,wet:Ee,width:se,height:ce,glassLayers:!!le.layeredGlass,anchors:le.u_markPass?le.surfaceFrame?.anchors:void 0,pbr:!Ze&&!le.u_markPass&&!le.coverageFilter?le.surfaceFrame?.pbr:void 0,coverageFilter:le.coverageFilter,historyOwner:!!le.historyOwner};if(bt.engraving&&!bt.index&&(e.activeTexture(e.TEXTURE0+14),Ie=e.getParameter(e.TEXTURE_BINDING_2D)),qe)for(let[He,ht]of(Array.isArray(qe)?qe:[qe]).entries()){if(!ht)continue;let fr;if(ht.brickField?(In.has(ht.sceneMeshId)||In.set(ht.sceneMeshId,Zn(e,{..._t,sharedShaders:Qb})),fr=In.get(ht.sceneMeshId)):fr=_s[He]??(_s[He]=Zn(e,_t)),(ht.sceneMeshId||ht.surfaceDecalId)&&e.depthFunc(e.LESS),fr.draw(ht,{...bt,historyFirst:le.historyOwner?.(ht),samplingScale:le.u_materialGridScale??1,geometryCode:le.surfaceFrame?.meshCodes?.get(ht.sceneMeshId),partGrid:le.spriteGrid}),ht.sceneMeshId&&bt.onModelingWork){let{geometryBytes:It,textureBytes:Ye,blockBytes:$r}=fr.stats;(It||Ye)&&bt.onModelingWork({kind:"upload",sourceIds:[ht.sceneMeshId],counts:{geometryBytes:It,textureBytes:Ye,blockBytes:$r}})}ht.blockTextures&&!bt.index&&!le.u_markPass&&bt.sceneryDeliveryFrame?.({id:ht.sceneMeshId,...fr.stats}),(ht.sceneMeshId||ht.surfaceDecalId)&&e.depthFunc(e.LEQUAL)}if(at){e.depthFunc(e.LESS);for(let[He,ht]of at.entries())ht&&(uo[He]??(uo[He]=Zn(e,_t)),uo[He].draw(ht,{...bt,historyFirst:le.historyOwner?.(ht),samplingScale:le.u_materialGridScale??1}));e.depthFunc(e.LEQUAL)}pt?.length&&(H??(H=j0(e,te,f?.glsl)),H.draw(pt,{...bt,artScale:le.spriteGrid??[1,1]})),!le.u_markPass&&le.surfaceFrame?.lighting?.display&&(ws??(ws=Zn(e,{cutaway:f?.glsl})),ws.draw(le.surfaceFrame.lighting.display,{...bt,pbr:null,lighting:null,historyFirst:le.historyOwner?.(le.surfaceFrame.lighting.display)})),rt&&(C.gaussianRows&&ue.rebind(),le.u_splatPaintPass&&e.colorMask(!0,!0,!0,!0),Pe.draw({...le.proxy,width:se,height:ce,wet:Ee,glassLayers:bt.glassLayers,scale:le.u_materialGridScale??1},le.u_paintPass||le.u_gaussianMaterialPass?3:le.u_idx||0)),Ie!==void 0&&me(14,Ie),Vr.bind(),Ze&&e.colorMask(!0,!0,!0,!0),e.depthMask(!1),!le.u_idx&&!le.u_coverageVotePass&&(e.enable(e.BLEND),e.blendFunc(e.ONE,e.ONE_MINUS_SRC_ALPHA))}else le.u_idx!==3&&e.disable(e.DEPTH_TEST);C.bindFilterRows?.(),C.gaussianRows&&ue.rebind(),C.footprints&&Q.rebind(),C.gaussianMaterials&&Xe.rebind(),C.pbr&&G.bind(),e.useProgram(C.p),C.set({...le,u_markPass:!!le.u_markPass,u_filterMatte:!!le.coverageFilter,u_meshDepthProxy:oe,u_geometryDepth:+(he||rt||ft),u_proxyGrid:le.proxy?[le.proxy.width/se,le.proxy.height/ce]:[1,1],u_portalCoverPlane:le.u_portalCoverPlane??vt,u_paintPass:!!le.u_paintPass,u_splatPaintPass:!!le.u_splatPaintPass,u_coverageVotePass:!!le.u_coverageVotePass,u_historyOwner:!!le.historyOwner,u_gaussianMaterialPass:!!le.u_gaussianMaterialPass,u_surfacePeel:!1,u_gaussianNormalCutoff:le.u_gaussianNormalCutoff??0,u_contourStage:le.contourStage??0,u_materialGridScale:le.u_materialGridScale??1,u_facingGridScale:le.u_materialGridScale??1,u_spriteLodGrid:le.spriteGrid??[1,1],u_viewport:[se,ce],u_lookViewport:[se,ce],...le.lookGrid&&{u_lookViewportScale:[le.lookGrid[0]/se,le.lookGrid[1]/ce]},u_focal:ce/2/le.tangent}),be&&(e.activeTexture(e.TEXTURE0+oe),Je=e.getParameter(e.TEXTURE_BINDING_2D),e.bindTexture(e.TEXTURE_2D,be)),ft&&(e.enable(e.DEPTH_TEST),e.depthFunc(e.LEQUAL),e.depthMask(!0),e.colorMask(!1,!1,!1,!1),C.set({u_idx:4}),c.draw(),e.colorMask(!0,!0,!0,!0),e.depthMask(!1),C.set({u_idx:le.u_idx??0})),le.u_idx===3?(c.drawSubset(le.indices),e.disable(e.DEPTH_TEST)):le.contourStage?(le.contourStage===2&&(C.set({u_contourStage:1,u_snap:1}),c.projectContours(),C.set({u_contourStage:2,u_snap:le.u_snap})),c.drawProjectedContours()):c.draw(),be&&me(oe,Je),e.disable(e.DEPTH_TEST),e.depthMask(!0)},$d=function(C,N,se,ce,le,ze,Ee,we,be,Je,Ie,qe,at,pt){let he=Ie?eo:bl;he.resize(se,ce),Vr.bind(),me(13,null),me(12,ks),Ts.bind(),e.bindFramebuffer(e.FRAMEBUFFER,he.framebuffer),e.viewport(0,0,se,ce),e.clearBufferfv(e.COLOR,0,vt),Ie&&e.clearBufferfv(e.COLOR,1,vt),e.clearBufferfv(e.DEPTH,0,[1]),e.disable(e.BLEND),e.enable(e.DEPTH_TEST),e.depthFunc(e.LESS);let rt;if(at||pt){let ft=[!!be,be?.airPockets,be?.layered,be?.atlas,!!qe?.media,!!at,!!qe?.lit,!!pt].join("/");if(!fi.has(ft)){let Ze=j({water:!!be,airPockets:be?.airPockets,layered:be?.layered,atlas:be?.atlas,environment:!!qe?.media,emitterFog:!!qe?.lit,relighting:at,cutaway:pt?f.glsl:void 0});fi.set(ft,n.program(Ze.SPR_VS,Ze.SPR_FS))}rt=fi.get(ft)}else rt=be?be.sprites??(be.sprites=n.program(be.sources.SPR_VS,be.sources.SPR_FS)):qe?.media?_d??(_d=n.program(U.SPR_VS,j({environment:!0}).SPR_FS)):vl;return e.useProgram(rt.p),rt.set({u_anc:14,u_sprTex:12,u_dat:0,u_depth:2,u_idxTex:9,u_pixTex:10,u_view:C.view,u_proj:C.projection,u_vp:[se,ce],u_splatPlane:Je,u_spriteCover:Ie??vt,u_rng:C.depthRange,u_time:le,u_keep:t.KIT.pixel.anchorKeep(N,C.footprint),u_ortho:+C.ortho,u_rmpN4:ea.gpu.lens,u_pview:C.view,u_peye:C.eye,u_tanF:C.tangent,u_asp:C.aspect,u_portho:+C.ortho,u_eGap:(ze?.gap??.3)/(2*C.radius),u_tol:3*C.footprint+.02,...Ee,...qe?.uniforms,...pt,...at&&{u_relight:zn},...Ee||qe?.media||at?{u_waterSpritePalette:we,u_rmp4:ea.gpu.ramps}:{}}),e.bindVertexArray(je),e.drawArraysInstanced(e.TRIANGLE_STRIP,0,4,Es),e.disable(e.DEPTH_TEST),me(13,he.textures[0]),he.textures[1]},kl=function(C,N,se,ce,le,ze,Ee){let we=m0(C,N,se,ce,le,t.KIT?.reflection,de,Ee?.captures&&(Ie=>Fn.reflectionPlan(Ee,Ie)));if(we?.sources&&N.reflectionSourceFrame&&N.reflectionSourceFrame({sources:we.sources,planarCaptures:we.captures.length,planarPixels:we.captures.reduce((Ie,qe)=>Ie+qe.width*qe.height,0)}),!we?.captures.length)return null;fo??(fo=n.texture());let be=[we.width*we.grid[0],we.height*we.grid[1]];me(23,fo),Nr(bd,be)||(e.texImage2D(e.TEXTURE_2D,0,e.RGBA8,...be,0,e.RGBA,e.UNSIGNED_BYTE,null),bd=be);for(let Ie of we.captures){let{width:qe,height:at}=Ie,pt=qe!==we.width||at!==we.height,he=pt?vd??(vd=ke()):md??(md=ke());he.resize(qe,at);let rt=C,ft=N.instances;ft&&Ie.plane.select&&(_i??(_i=Vi()),rt=_i(C,ft,N.changedRows).world,ft=void 0);let Ze=N.time??C.lookSnapshot?.time??0,_t=vr?.clock(C,N).scene??Ze;rt=v0(rt,Ie.plane,_t,t);let bt={...N,instances:ft,order:void 0,changedRows:void 0,water:!1,reflections:!1,raw:N.raw??!1,outline:!1,dither:0,damp:!1,edges:!1,clean:!1,tone:!1,fade:0,[Ta]:void 0,[Rc]:Ie.plane.id};mo(rt,bt,qe,at,he.framebuffer,Ie.camera,Ie.equation,0,!0,ze),e.bindFramebuffer(e.READ_FRAMEBUFFER,he.framebuffer),me(23,fo);let He=Ie.slot%2*we.width,ht=Math.floor(Ie.slot/2)*we.height;pt?(dl??(dl=n.allocate("Framebuffer")),e.bindFramebuffer(e.DRAW_FRAMEBUFFER,dl),e.framebufferTexture2D(e.DRAW_FRAMEBUFFER,e.COLOR_ATTACHMENT0,e.TEXTURE_2D,fo,0),e.blitFramebuffer(0,0,qe,at,He,ht,He+we.width,ht+we.height,e.COLOR_BUFFER_BIT,e.LINEAR)):e.copyTexSubImage2D(e.TEXTURE_2D,0,He,ht,0,0,qe,at)}let Je=N.reflectionDetail!==!1&&C.water.reflectionClusters;return e.texParameteri(e.TEXTURE_2D,e.TEXTURE_MIN_FILTER,Je?e.NEAREST_MIPMAP_LINEAR:e.NEAREST),Je&&(e.bindFramebuffer(e.DRAW_FRAMEBUFFER,null),e.generateMipmap(e.TEXTURE_2D)),e.activeTexture(e.TEXTURE0),we},El=function(C,N,se){let ce=N.reconstruction??C.look?.reconstruction;if(ce===void 0||ce===!1)return{world:C,frame:N};let le=C,ze=N.instances,Ee=ze?se(C,ze,N.changedRows):null,we=gm(t,Ee?.world??C,N,ce);return we===(Ee?.world??C)?{world:C,frame:N}:{world:we,frame:{...N,[dm]:{source:le,layout:ze},instances:void 0,changedRows:void 0}}},Rs=function(C,N,se,ce,le,ze,Ee=vt,we,be=!1,Je=0){let Ie=N[dm],qe=Ie?.source??C,at=gd(Ee===vt?0:N[Qu]??1),pt=at.transparency,he=ze??or(C,N,se,ce),rt=t.KIT?.viewPoses;rt?.forWorld(C)?.active&&(C=rt.frame(C,{...Or(he),ortho:he.ortho},{enabled:N.viewPoses!==!1})),C.shadowLod&&N.shadowArt!==!1&&(C=t.KIT?.shadowArt?.frame(C,he.shadowFootprint)??C);let ft=C.gaussianHarmonics,Ze=N.gaussianColor??ft?.colorMode??"baked";if(!["baked","rgb","palette"].includes(Ze)||Ze!=="baked"&&!ft)throw new TypeError("Gaussian RGB and palette modes need live imported harmonics");let _t=lh(C,N.gaussianPartProxies??C.gaussianPartProxies),bt=Ze!=="baked"&&ji(C,N.gaussianMaterials??C.gaussianMaterials),He=Ze==="baked"?N.raw??!1:Ze==="rgb",{outline:ht=!0,dither:fr=.35,scale:It=1}=N,Ye=C.look??{},$r=N.pbrMaterials??Ye.pbrMaterials;if($r&&!t.KIT?.pbr)throw new Error("PBR materials need the Ink Studio KIT");let Ln=N.surfaceLightRamps??Ye.surfaceLightRamps,nt=t.KIT?.pbr?.prepare($r,N.pbrLights,{palette:C.pal,paletteRoles:C.paletteRoles,surfaceLightRamps:Ln,specularSampling:N.pbrSpecularSampling,paintShadowBands:N.shadowBandPaint!==!1}),On=Ee===vt&&!we&&!be&&(N.livePixelBoundaries??Ye.livePixelBoundaries),un=t.KIT?.livePixelBoundaries;if(On!==void 0&&On!==!1&&!un)throw new Error("Live pixel boundaries need the Ink Studio KIT");let Ma=un?.prepare(On),Pa=qo.prepare(N.gaussianFilter??Ye.gaussianFilter),jn=!He&&Fe?.prepare(Ye.stable,N.stable,N.ditherSpace),Nn=N.splatOrder??Ye.splatOrder,$t=Uh(Nn==="selective"?"center":Nn,N.surfaceOrder??Ye.surfaceOrder),ha=N.engraving!==!1&&!!C.engraving,Dr,Va=He||be?!1:N.colorClusters??Ye.colorClusters;if(Va!==void 0&&Va!==!1&&!ho)throw new Error("Color clusters need the Ink Studio KIT");let dr=ho?.prepare(Va),go=He||be?!1:N.boundaryCels??Ye.boundaryCels;if(go!==void 0&&go!==!1&&!pl)throw new Error("Boundary cels need the Ink Studio KIT");let wi=pl?.prepare(go,{scenePalette:C.pal,paletteRoles:C.paletteRoles}),zs=!be&&Ee===vt,xo=zs&&(N.shotCorrections??Ye.shotCorrections),yo=zs&&N.captureShotCorrectionSurface===!0,Gn=t.KIT?.shotCorrections;if((xo!==void 0&&xo!==!1||yo)&&!Gn)throw new Error("Shot corrections need the Ink Studio KIT");let _o=Gn?.prepare(xo),Ms=dr||wi,Un=_o||yo,wo=Ms||Un,Ps=Ee===vt?N.colorClusterHistory??at.clusters:at.clusters;!be&&!dr?.coherent&&Ps?.clear();let ki=vr?.clock(C,N),Et=ki?.time??N.time??C.lookSnapshot?.time??0,zt=ki?.scene??(N.stepAnimation!==!1&&Ye.pixel?Math.floor(Et*10)/10:Et);if(N.strictContract){if(!vr)throw new Error("Strict frame validation needs the Ink Studio KIT");vr.requirePortable(C,N)}!He&&C.pal.length>_r&&!dd.has(C.pal)&&(dd.add(C.pal),console.warn("Ink Studio WebGL resolves the first "+_r+" of "+C.pal.length+" scene swatches. Use raw: true to draw baked colors without palette resolve."));let Cs=vr?.hasStages(C,N)&&!vr.compatibility(C,N).length,ko=N.passQuality??Ye.passQuality;if(ko&&!Fn)throw new Error("Pass quality needs the Ink Studio KIT");let Ds=N.jointPriority??Ye.jointPriority,To=t.KIT?.jointPriority;if(Ds&&!To)throw new Error("Joint priorities need the Ink Studio KIT");let Is=To?.prepare(Ds),Eo=Is&&To.at(Is.windows,Et),$a=Fn?.prepare(ko);Eo&&($a=Fn.prioritize($a,Eo.picture));let Ti=$a?JSON.stringify([ko,N.silhouetteProtection??Ye.silhouetteProtection,Eo?.picture]):"",Hd=N.cutaway??Ye.cutaway;if(Hd&&!f)throw new Error("Cutaways need the Ink Studio KIT");let fn=f?.prepare(Hd),Ei=fn&&f.uniforms(fn,he.setback);if(!be&&Ee===vt){let fe=fn?JSON.stringify(fn):null;fe!==Sd&&(Dt=!1),Sd=fe}let Yd=N.stableDetail??Ye.stableDetail;if(Yd&&!l)throw new Error("Stable detail needs the Ink Studio KIT");let Jd=l?.prepare(Yd),Zd=Jd?.texture??[0,0],Bs=Jd?.geometry??[0,0],Qd=[...Zd,...Bs];Nr(Rd,Qd)||(Dt=!1),Rd=Qd;let Pl=ll?.transparency(N.stableTransparency??Ye.stableTransparency)?.depthTolerance??0,dn=He?null:ui?.prepare(Ye.detailBudgets),Bt=!He&&(N.coverageAware??Ye.coverageAware)===!0,tg=He||Bt?void 0:N.tone??Ye.tone,pn=Od(tg),Cl=!He&&(N.clean??(!!Ye.clean&&!pn?.preserveDots)),ep=dn?.affectsCleanup&&(Cl||dn.enablesCleanup||dn.protectsGaps),tp=N.paletteConstraints??Ye.paletteConstraints,rg=N.areaLights!==!1&&C.areaLights?.length||Array.isArray(N.areaLights)&&N.areaLights.length||(N.volumeLighting??C.volumeLighting)?.spots?.length,Dl=qr&&(N.relighting??C.relighting),Ls=N.shotLighting??C.shotLighting;if(Ls&&!Nt)throw new Error("Shot lighting needs the Ink Studio KIT");let Il=N.coverageFilter??Ye.coverageFilter;Il!==st&&(tt=Qp.prepare(Il),st=Il);let rr=N.instances,Bl=N.afterimages??Ye.afterimages,rp=!be&&!N.order&&Bl!==void 0&&Bl!==!1;if(rp&&!ys)throw new Error("Afterimages need the Ink Studio KIT");let Ai=rp?ys.prepare(Bl):[],ag=i||Ai.length?null:kl(C,N,he,se,ce,0,$a);if(rr&&(nt||Be.has(C)||Cs||$a?.rows||Ai.length||dr||Ma||N[Ta]||N.order||Pl||Dl||Ls||rg||jn?.anchorSpaces?.size||C.engraving||C.splatFootprints||Ia(rr).hasSplatFootprints||C.opticalSplats||Ia(rr).hasOpticalSplats||!He&&(tp||Ye.pixel&&C.pix||ep||dn?.fineOn||dn?.fineOff||tt?.varied))){_i??(_i=Vi());let fe=_i(C,rr,N.changedRows);C=fe.world,N={...N,changedRows:fe.changedRows},rr=void 0}let ap=N.afterimageHistory??at.afterimages,Ao=Je;if(!be&&(N.resetAfterimages||!Ai.length)&&ap?.clear(),Ai.length){let fe=ap.frame(C,Et,Ai,{source:qe,layout:Ie?.layout??N.instances,poseTime:zt,bornAt:N.bornAt,withdrawal:N.sampleWithdrawal??C.sampleWithdrawal??0});fe.length&&(Ao=C.count,C=ys.append(C,fe))}let ng=!i&&Ai.length?kl(C,{...N,instances:rr},he,se,ce,Ao,$a):ag,Tr=Cs&&vr.stagePlan(C,N,zt,{skipMasks:N.lookMasks===!1,blueNoise:fe=>t.KIT.procedural.materials.blueNoise(fe),query:()=>t.KIT.world.query.fromScene(C,zt)}),Ro=Id(C,N,$a,Ti,Ao||C.count),Ot=!He&&Nd(C,tp,N.lookMasks===!1),So=!He&&!Tr&&!Bt&&!!(jn?.anchorSpaces?.size||Ot?.palettes.some(fe=>fe.anchor&&fe.anchor.dither!=="screen")),ta=!!Ot?.masked;ta&&!Bt&&(Oa??(Oa=ke(2)));let Os=!be&&Ee===vt,np=N.protectedPixels??Ye.protectedPixels;if(Os&&np&&!We)throw new Error("Protected pixels need the Ink Studio KIT");let ip=Os&&np&&We.prepare(Ye.protectedPixels,N.protectedPixels,{scenePalette:C.pal,paletteRoles:C.paletteRoles}),op=Os&&(N.highlightCels??C.highlightCels),sp=Os&&!Bt&&(N.shoreFoam??C.shoreFoam),Ll=fn&&(fe=>f.margin(fn,...fe,-(he.view[2]*fe[0]+he.view[6]*fe[1]+he.view[10]*fe[2]+he.view[14])-he.setback)>=0),Ri=ip?We.project(ip,C,he,{w:se,h:ce,time:zt,clip:Ll}):null,cp=sp&&Ae?.frame(sp,C,he,{w:se,h:ce,time:Et,clip:Ll}),Ol=op&&Le?.prepare(op,{scenePalette:C.pal,paletteRoles:C.paletteRoles}),ma=A0(C,N);if(ma&&!t.KIT?.curveSplats?.renderKernel)throw new Error("Finite curves need the Ink Studio KIT");let js=typeof N.hybridDepthFrame=="function",lp=!!(Ri?.coordinates.size||cp?.length||Ol?.length||N[Ta]?.depth||Un),ra=N.water!==!1&&C.water?.count?C.water:null,jl=t.KIT?.pixel,Lt=!He&&!!(Ye.pixel&&C.pix&&jl?.gpu),ar=He?null:C.glass,Er=!He&&!Bt&&!Tr&&!ra&&!ar&&!we&&Ee===vt&&!be&&!_t&&Ze==="baked"?tt:null,up=Ee===vt&&!we&&!be&&!He&&!Tr&&!Bt&&!ta&&!ra&&!ar&&!_t&&Ze==="baked"&&!rr,fp,Ir;if(Ma)if(Bt||ta||Er||ra||ar||C.opticalSplats||ma||_t||Ze!=="baked"||$t)N.livePixelBoundaryFrame?.({w:se,h:ce,skipped:"incompatible-visibility"});else{if(fp=un.region(Ma,se,ce),se*2>Math.min(de,ur[0])||ce*2>Math.min(de,ur[1]))throw new RangeError("Live pixel boundary samples exceed the WebGL device limit");pa??(pa=Xp(e,{api:un,kit:t.KIT,target:ke,table:_e,program:O,textureUnit:me,fullscreen:Vt,maxSize:de,resources:n})),pa.prepare(C,Ma)?Ir=pa:N.livePixelBoundaryFrame?.({w:se,h:ce,skipped:"no-matching-features"})}Ee===vt&&!be&&!Ir&&pa?.clear();let hn=!nt&&!Ir&&up&&Xn.prepare(N.surfaceHistory??Ye.surfaceHistory),dp=!nt&&!Ir&&up&&!Er&&!hn&&!So&&!pn&&!Ot&&!!Ye.pixel&&N.damp!==!1,pp=lp||js||ma||!!hn||dp||!!Ir,nr=pp?Kt??(Kt=ke(3)):ta&&!Bt?Oa:mt,hp=C.ao?C.ao.k??.5:0,Ns=t.PixelLook.framePalette?.(C,N,{grading:!He&&!Tr,tone:!He&&!Bt})??{grade:N.ignoreLookGrade?void 0:C.anim?.grade},mp=!He&&!Tr&&!be&&!pn&&!!Ns.grade;if(i){let fe=Object.entries({"per-pixel materials":Lt,"glass beams":ar,"ambient occlusion":!He&&!Tr&&hp>0,"tone mapping":pn,"palette grading":mp,"palette constraints":Ot,"spatial dither":So,"coverage filtering":Er,"coverage-aware resolve":Bt,water:ra}).filter(([,Me])=>Me).map(([Me])=>Me);if(fe.length)throw new Error(`Ink Studio WebGL simple resolve does not support ${fe.join(", ")}. Disable these features or use resolve: 'auto'.`)}let Gs=Array.isArray(Ye.optics)&&Ye.optics.some(fe=>fe.driver)?N.time??C.lookSnapshot?.time??0:void 0;!He&&ra&&(Ye.optics!==li||C!==fa||Gs!==ro)&&(li=Ye.optics,fa=C,ro=Gs,Sn=t.RenderStages?.optics(Ye.optics,{palette:C.pal,roles:C.paletteRoles,time:Gs,query:()=>C.lookSnapshot?.query??C.surfaceEffects?.query??t.KIT?.world?.query.fromScene(C,Gs),blueNoise:t.KIT?.procedural?.materials?.blueNoise}));let Us=He?null:Sn;ra&&(ra!==Rn||Ot!==Jr||Us!==cr)&&(Rn=ra,Jr=Ot,cr=Us,ci=(Ot||Us)&&ra?.mapColors?ra.mapColors((fe,Me)=>Us?.transform({kind:"medium",medium:fe,mediumKind:Me})??t.PixelLook.mediumTransform(Ot,{medium:fe,mediumKind:Me})):ra);let aa=ra?ci:null;aa&&(Ea??(Ea=ke(3)),ua??(ua=ke(3)));let Ar=!1;if(Bt&&(C.refract??6)>0&&Ue>=(aa?5:4)){if(C!==ud||C.data!==fd||N.changedRows?.length!==0){let fe=[];for(let Me=0;Me<C.count;Me++)Math.round(C.data[Me*16+11])&256&&fe.push(Me);Nr(lo,fe)||(lo=Int32Array.from(fe)),ud=C,fd=C.data}Ar=!!lo?.length}Ar&&(zr??(zr=ke(1,{depth:!0})),zr.resize(se,ce),aa?oi??(oi=ke(5)):Ra??(Ra=ke(4)));let Gt=aa?Ar?oi:Ea:Ar?Ra:lt,Rr=aa?ua:gt,vp=rt?.source(C)??C,Fo=vp!==Wa||C.data!==gl||C.count!==xl||rr!==As,zo=!!(C.materialPixelStyles||rr&&Ia(rr).hasMaterialPixelStyles),bp=N.splatCoverage??Ye.splatCoverage??"legacy",gp=o?.coverageMode?.(bp)??["legacy","continuous","soft"].indexOf(bp);if(gp<0)throw new RangeError("Splat coverage must be legacy, continuous or soft");let xp=N.coverageVote??Ye.coverageVote,va;if(xp&&!Er&&!He&&!be&&!Tr&&!pn&&!Lt&&!Ot&&!So&&!aa&&!ar&&!rr&&!_t&&Ee===vt&&!we&&(Ke??(Ke=Hp(e,{samples:ke(2),source:ke(),resources:n,table:_e,program:O,textureUnit:me,fullscreen:Vt,maxSize:de,paletteSize:_r})),Ke.prepare(C,xp,Math.min(C.pal.length,_r)))){if(va=Ke,se*2>Math.min(de,ur[0])||ce*2>Math.min(de,ur[1]))throw new RangeError("Coverage vote samples exceed the device viewport or texture limit");va.samples.resize(se*2,ce*2),va.source.resize(se,ce)}let Ft=!hn&&!Er&&!So&&!He&&!ma&&!Tr&&!pn&&!Lt&&!Bt&&(N.colored??!0),mn=Dd(C,dn),ba=!!ep&&!!mn?.flags,yp=ba&&dn.protectsGaps,Si=yp&&!Ft,Mo=Cl||ba&&dn.enablesCleanup,vn=dp&&!Ft,_p=Ee===vt&&!be;_p&&!hn&&ja?.clear(),_p&&!vn&&Na?.clear();let wp={target:ke,program:O,textureUnit:me,fullscreen:Vt};hn&&(ja??(ja=vu(e,wp))),vn&&(Na??(Na=vu(e,wp)));let Nl=(hn?ja:vn?Na:null)?.labels(C.count),qs={w:se,h:ce,time:Et,camera:he,layout:C.count,source:N.surfaceHistorySource??N.renderHistoryKey??qe},kp=N.resetRenderHistory===!0||N.resetSurfaceHistory===!0,Ws=Ft?2:1,Fi=se*Ws,zi=ce*Ws;if(Fi>de||zi>de||Fi>ur[0]||zi>ur[1])throw new RangeError("Ink Studio frame exceeds the WebGL viewport or texture size limit");le||(e.canvas.width!==se&&(e.canvas.width=se),e.canvas.height!==ce&&(e.canvas.height=ce));let ig=se!==da.width||ce!==da.height;if((Fo||Ti!==Fd||ig||le!==wd||mn!==kd||!vn||aa!==hs||aa&&N.time!==mr)&&(Dt=!1),Pa?.compensated&&(er??(er=!!(e.getExtension("EXT_color_buffer_float")||e.getExtension("EXT_color_buffer_half_float"))),er)){let fe=function(Me){return St.has(Me)||St.set(Me,ke(Me.textures.length,{halfColor:!0})),St.get(Me)};var Q_=fe;Gt=fe(Gt),Ft&&(Rr=fe(Rr))}Gt.resize(Fi,zi),Rr.resize(Ft?se:1,Ft?ce:1),Ir&&(Ft||Ir.sampleColor.resize(se*2,ce*2),Ir.sampleOwner.resize(se*2,ce*2));let Gl=!!Ir||lp||!!Nl||!!dr||!!wi||!!N[Ta]||Lt||!!Ot&&!Bt||ba,Ul=Gl||js||ma;nr.resize(Ul?se:1,Ul?ce:1);let Vs=ft&&N[Eu];Vs&&(Ur??(Ur=ke()),Ur.resize(se,ce)),ba&&(sn??(sn=_e(512,7,de))),zo&&(ln??(ln=_e(512,16,de))),dt.resize(Lt?se:1,Lt?ce:1),we&&Lt&&N.edges!==!1&&(eo??(eo=ke(2,{depth:!0}))),Mo&&wr.resize(se,ce);let Po=bt&&Ze==="palette";Po&&(ut??(ut=Dh({target:ke,program:O,textureUnit:me,fullscreen:Vt})),ut.resize(se,ce),Dt=!1);let Ka=!He&&Nh(C,N.splatPaint??C.splatPaint);Ka&&(Ve??(Ve=Gh({table:_e,target:ke,maxSize:de,program:O,textureUnit:me,fullscreen:Vt})),Ve.resize(se,ce),Dt=!1),vn&&da.resize(se,ce);let Mi=C.paintCorrections,na=C.data,$s=!1;if(Mi&&N.paintCorrections!==!1){Ga?.length!==C.count*16&&(Ga=new Float32Array(C.count*16)),Ga.set(C.data.subarray(0,C.count*16));let{view:fe,ortho:Me,eye:ct}=he;$s=Mi.paint(Ga,C.pal,{direction:[fe[2],fe[6],fe[10]],...Me?{}:{eye:ct}}),na=Ga}let Ks=$s?he.view:void 0;Tr&&(na=vr.materialData(Tr,C,na));let Xa=Ze==="baked"&&l0(t,C,N,he,Et,zt,na,Lt);Xa&&(na=Xa.data),(Xa||yi)&&(Dt=!1),(Ks||Fa)&&(!Ks||!Fa||!Nr(Ks,Fa))&&(Dt=!1),Fa=Ks;let qn=Lt&&($s||!!Ao||!!C.opticalSplats);qn&&(Pr??(Pr=ke(2)),Pr.resize(se,ce));let Wn=Ee===vt?vt:mm(Ee,he),bn=ki?.direction??K?.prepare(Ye.artDirection,N.artDirection),Ha=ki??K?.motion(bn,Et,N.skyTime??Et,zt),Xs=Ha?[Ha.falling,Ha.rain]:[zt,zt],ql=Xs.some(fe=>fe!==zt)||["foliage","cloth","rain","water","emissive"].some(fe=>bn?.cadence[fe]!==void 0),Hs=bn?.windResponse,Wl=Oe&&Re&&(ql||Hs?.water||Hs?.emissive)&&(N.windField??C.windField??C.weatherBinding),Co=()=>[0,0],Vl=[0,0];if(Wl){let fe=Oe.timeline(C,N,Et,bn,t.KIT?.weather?.tracks),Me=Oe.opticalWeather(C,N,fe,N.weatherFronts!==!1),ct=Oe.wind(C,N,{...fe,weather:Me}),jt=Mt=>ct.windAt?.(bn?.cadence[Mt]===void 0?fe.skyTime:N.skyTime??Ha[Mt])??ct.wind.velocity;Co=Mt=>Re.frame(jt(Mt)).flex,bn?.cadence.rain!==void 0&&(Vl=jt("rain"))}let Ut=Wd(aa,he,Ha?.water??zt,Ee,ng,se,ce,N.reflectionDetail!==!1,N);Ut&&(Ut.u_waterWindGain=(Hs?.water??0)*Math.hypot(...Co("water")));let yt=ee.prepare(C,N,he,Et,se,ce,be,Ee);if(Ut?.u_waterReflectionProxyBase){let fe=Qa(C.pal[0]??0),[Me,ct,jt]=yt?.reflectionColors??[fe,fe,fe];Object.assign(Ut,{u_waterProxyGround:Me,u_waterProxyHorizon:ct,u_waterProxySky:jt})}(yt||Td)&&(Dt=!1),Td=!!yt;let Rt=Ut&&Vd(Ut,!!yt?.media);ha=N.engraving!==!1&&!!C.engraving,ha&&(Dt=!1);let Ys=(N.splatFootprints??Ye.splatFootprints)!==!1&&!!C.splatFootprints?.styles.length,Tp;if(Ys){if(!ae)throw new Error("Splat footprints need the Ink Studio KIT");Q??(Q=n0(e,ae,n,Ce,de)),Tp=Q(C)}let Pi=!!C.opticalSplats;if(Pi){let fe=t.KIT;on=fe.optical.frame(C,he,fe.splatFrames.create(C,zt,fe.M),null,on),Pn??(Pn=_e(1536,Mn,de)),Pn.upload(on)}(Pi||mi)&&(Dt=!1),mi=Pi;let Jt=t.KIT,$l=(Dl||Ls)&&Jt.splatFrames.create(C,zt,Jt.M),Kl=nt&&Jt.pbr.splatBindings(C,nt),Ya;if(Dl){let fe=Jt.environmentFrame.timeline(C,N,Et,Jt.artDirection.prepare(Ye.artDirection,N.artDirection),Jt.weather?.tracks);Ya=qr.rows(C,qr.frame(C,N,fe),$l,null,pi),Ya&&(pi=Ya)}if(Ls){let fe=Nt.frame(C.shotLighting,N.shotLighting,Et),Me=Nt.rows(C,fe,$l,Ya,no);Me&&Me!==Ya&&(no=Me),Ya=Me}let ga=!!Ya;ga&&(di??(di=_e(512,zn,de)),di.upload(Ya));let Ep=Jt?.procedural?.brickMeshes,Js=C.brickMeshes?Ep.frame(C,N.brickMeshes):[],og=Js.flatMap(({assets:fe})=>fe.shadow?[fe.shadow]:[]),Ca=ve.prepare(C,N,Et,be,he,og),sg=Ol?.length&&Le.frame(Ol,C,he,{w:se,h:ce,time:Et,lights:Ca?.areas??[],cutoutShadows:N.cutoutShadows,shadowShells:N.shadowShells,spriteSurfaces:N.spriteSurfaces===!1?!1:C.spriteSurfaces,spriteAtlases:N.spriteAtlases===!0?C.spriteAtlases:N.spriteAtlases,spriteAtlasMode:N.spriteAtlasMode,clip:Ll});ga=ve.compose(Ca,C,zt,Ya,ga),ve.fog(Ca,C,N),Ca&&(Dt=!1,yt&&(yt.emitters=Ca,yt.uniforms={...yt.uniforms,...Ca.uniforms})),yt&&(yt.lit=!!(yt.lit&&Ca)),(ga||hi)&&(Dt=!1),hi=ga;let Zs=mn?.fine??C.fine,Xl=!He&&!!Zs,Ja=pm(C.pal),Ci=Math.min(C.pal.length,_r),Br=C.fog??{},Hl=N.previousWorld&&N.previousWorld===Wa&&Wa.data===gl&&C.count===xl&&!rr&&!As&&!Mi&&!Wa.paintCorrections&&!C.anim&&!Wa.anim,Vn=!Fo||Hl?N.changedRows:void 0,Yl=Tr||Ed||Xa||yi?void 0:Vn&&Mi?[...new Set([...Vn,...Mi.dirtyRows.filter(fe=>fe*512<C.count)])]:Vn,Di;if(rr)wl??(wl=om(_e,Vr,de)),Di=wl.bind(rr,C,Yl,As!==rr,na);else if(ha){if(!Te)throw new Error("Engraving needs the Ink Studio KIT");Se??(Se=Yh(Te));let fe=Se(C,na,Yl,N.engravingLight??[-.45,.8,.55]);Vr.upload(fe.data,fe.data.length,fe.changedRows),Dr=fe.uniforms}else Vr.upload(na,C.count*16,Yl);let xa,Jl=+(N.facingColors===!1)|+(N.directionalColors===!1)<<1;if(!He&&Jl!==3&&Tt&&C.surfaceData&&(tr.has(C)||tr.set(C,Tt.table(C,(fe,Me)=>lr.prepareFacing(fe,C.pal,C.paletteRoles,Me),fe=>lr.prepareDirection(fe,C.pal,C.paletteRoles))),xa=tr.get(C),xa)){Wr??(Wr=_e(Tt.width,xt,de));let fe=Tt.pose(xa,C,zt,(Me,ct)=>t.KIT.splatFrames.create(Me,ct,t.KIT.M));xa!==vi||fe?Wr.upload(xa.data):Wr.bind(),vi=xa}if(zo&&Bd(C,rr,Di,Vn),Xl&&(Fo||yl!==Zs)){let fe=Hl&&!mn&&yl===Wa.fine?N.changedFineRows:void 0;bi.upload(Zs,C.count*12,fe),yl=Zs}else bi.bind();Ud(C.anim?.bones),ga=Be.compose(C,N,he,zt,ga),Be.has(C)&&(Dt=!1);let Ap=[he.view[2],he.view[6],he.view[10]];if(qe.spriteReconstruction&&!te)throw new Error("Sprite reconstruction needs the Ink Studio KIT");let Zl=qe.spriteReconstruction&&te.resolve(qe,{eye:he.eye,back:Ap,ortho:he.ortho,focal:he.projection[5]*ce*.5,setback:he.setback,time:Et,mode:N.spriteReconstruction,impostorBlend:N.impostorBlend,protectedLOD:N.protectedLOD}),Sr=Zl?.mask,Kr=Zl?.rows;Sr?(V??(V=_e(128,pe,de)),Z!==Sr?V.upload(Float32Array.from(Sr.codes)):V.bind(),Sr!==Z&&(Dt=!1)):Z&&(Dt=!1),Z=Sr,qe.spriteReconstruction&&!be&&Ee===vt&&N.spriteReconstructionFrame?.(Zl??{geometryRows:qe.count,states:[]});let Rp=s?.amount(N.sampleWithdrawal??C.sampleWithdrawal??0)??0,Do=C.reliefLOD!==void 0?t.KIT.procedural.lod.relief.frame(C,N,{view:he.view,width:se,height:ce,focal:he.projection[5]*ce*.5,ortho:he.ortho,near:he.clipNear,far:he.clipFar,setback:he.setback},!be&&Ee===vt?N.reliefLODFrame:void 0):[];!be&&Ee===vt&&((Do.length!==fl.length||Do.some((fe,Me)=>fe!==fl[Me]))&&(Dt=!1),fl=Do);let Qs=N.meshes===!1||C.meshes===void 0&&!Do.length?[]:t.KIT.sceneMeshes.layers(C,N.meshes,Do,N.scanPaint).filter(fe=>!te?.hidden(Sr?.meshCodes.get(fe.sceneMeshId))),Ii=Js.length?Ep.layers(Js):[],Ql=N.spriteSurfaces===!1?null:C.spriteSurfaces,Sp=N.surfaceDecals!==!1&&C.surfaceDecals?.sample(Et,N).layers,Io=[Ql].flat().concat(Qs,Ii,Sp||[]),eu=N.simulationMaterialLayers===!1?void 0:t.KIT?.sceneMeshes?.simulationFrame(Io,{time:Et,query:()=>C.lookSnapshot?.query??C.surfaceEffects?.query??t.KIT.world.query.fromScene(C,Et),report:!be&&Ee===vt?N.simulationMaterialLayersFrame:void 0});if(!be&&Ee===vt){let fe=eu?.size?JSON.stringify([...eu.values()].map(Me=>Me.amounts)):void 0;fe!==pd&&(Dt=!1),pd=fe}let tu=nt&&($l||Jt.splatFrames.create(C,zt,Jt.M));nt&&(nt.shadows=Jt.pbr.shadows.prepare(nt,C,tu,{layers:Io,enabled:N.pbrShadows!==!1,curveMode:ma?"curves":"splats",shadowArt:N.shadowArt,footprint:2*(he.distance-(he.setback??0))*he.tangent/ce,surfaceOptions:{time:Et,interfaceTime:N.interfaceTime,enabled:N.cutoutShadows!==!1,shadowShells:N.shadowShells,surfaces:Ql,sprites:N.spriteAtlases===!0?C.spriteAtlases:N.spriteAtlases??C.spriteAtlases,atlasMode:N.spriteAtlasMode}}));let Bo=nt&&Jt.pbr.rampTable(nt),ru=!Tr&&!$s,Fp=nt&&[C,C.data,C.count,C.pix,C.renderMetadata,C.surfaceData,C.gaussianHarmonics,C.splatRoughness,C.materialAlbedo,$r,zt,ru,C.pal,C.paletteRoles,Ln,N.shadowArt,C.look?.shadowArt,!!nt.shadows,C.rest,C.curveRest,nt.hasBands],zp=nt&&N.changedRows?.length===0&&!C.anim?.bones&&!C.anim?.rig&&!C.reconstructionPose&&J&&Fp.every((fe,Me)=>fe===J[Me])&&Nr(Bo.rows,X);nt&&!zp&&(re=Jt.pbr.restTable(C,nt,tu,Kl));let ec=nt&&C.count+Bo.rows.length/4,au=nt&&ec+(re.offsets?.length??0)/4+re.transforms.length/4,nu=nt&&Jt.pbr.shadows.pack(nt.shadows,au),iu=nt&&au*4+nu.rows.length,ou=nt&&{...Jt.pbr.uniforms(nt,Bo),...nu.uniforms,u_pbrRows:$,u_pbrRampOffset:C.count,u_pbrRestOffset:re.offsets?ec:-1},su=zp&&ne?.length===iu;if(nt&&!su){(!ne||ne.length!==iu)&&(ne=new Float32Array(iu));for(let fe=0;fe<C.count;fe++){let Me=Kl(fe),ct=fe*4,jt=nt.shadows?.receives?.(fe)!==!1;if(ne[ct+3]=Me?(Me+.5*(C.splatRoughness?.[fe]??.45))*(jt?1:-1):0,Me){let Mt=Jt.pbr.splatNormal(C,fe,tu(fe),Jt.M);ne.set(Jt.pbr.encodeNormal(Mt),ct),ne[ct+2]=ru?C.materialAlbedo?.[fe]??0:0}}ne.set(Bo.rows,C.count*4),re.offsets&&(ne.set(re.offsets,ec*4),ne.set(re.transforms,ec*4+re.offsets.length)),X=Bo.rows,J=Fp}nt&&(!su||nt.shadows)&&(ne.set(nu.rows,au*4),G??(G=_e(512,$,de)),G.upload(ne));let ya,Lo,_a,br;if(Er){if(se*2>Math.min(de,ur[0])||ce*2>Math.min(de,ur[1]))throw new RangeError("Coverage filtering exceeds the device viewport or texture limit");Ne??(Ne=th({target:ke,table:_e,maxSize:de,program:O,textureUnit:me,fullscreen:Vt})),br=Ne.prepare(C,Er,se,ce,ma)}if(So){if(!Fe)throw new Error("Spatial dither needs the Ink Studio KIT");ge??(ge=Zh(Fe,_e,de)),ya=ge(C,jn||void 0,N.changedRows,he.view),xe??(xe=ke(2,{floating:!0})),xe.resize(se,ce)}N.engraving!==!1&&(ma&&C.engraving||Io.some(fe=>fe?.surfaceCharts?.some(Me=>Me.engraving||fe.sceneMeshId&&C.look?.engraving)))&&(ye??(ye=Jh(Te,_e,de,t.KIT?.curveSplats?.renderKernel)),Lo=ye(C,Io,N,ma)),(ya||Lo||Er)&&(Ua.bind(),Vr.bind());let cu=ma&&{pbrTargets:Kl,pbrUseAlbedo:ru,pbrReceives:nt?.shadows?.receives,time:zt,restMarks:ya,engraving:Lo,filter:Er,drawOrder:N.order,planes:[Wn,we?.plane],geometryCode:Sr&&(fe=>Sr.codes[fe]),curveSubdivision:fn?!1:N.curveSubdivision??Ye.curveSubdivision,strandLod:(N.curveLod??Ye.curveLod)!==!1&&!fn&&!we&&!be&&!Wn.slice(0,3).some(Boolean),protectedLOD:N.protectedLOD,strandLODFrame:!be&&Ee===vt?N.strandLODFrame:void 0,strandForbidden:Pi?fe=>on[fe*t.KIT.optical.stride+3]:void 0,keep:fe=>(!Ro||Ro.keep[fe])&&!te?.hidden(Sr?.codes[fe]),visible:s&&(fe=>s.visible(fe,Rp))},pr=cu&&Mu(t.KIT,C,na,he,se,ce,cu);if(Cd(C,N,he,zt,Fo,Di,se,ce,It,Pl,pt,qe,Xs,Vl,Ro,Sr,pr?.rows,!Di&&!ha&&!$t&&na===C.data?na:void 0),Lt){let fe=()=>{let ct=Xa?.pixels??C.pix;if(!nt)return ct;let jt=ct.slice();for(let Mt=0;Mt<C.count;Mt++)Math.abs(ne[Mt*4+3])>=1&&(jt[Mt*8]=0);return jt},Me=!!nt!==ea?.pbr||nt&&!su;if(Fo||ea?.world!==C||ea.values!==C.pix||ea.ramps!==C.ramps||ea.rampOff!==C.rampOff||ea.patterns!==C.pats||Me){let ct=!nt&&!Me&&!Xa&&!yi&&Hl&&ea?.world===Wa&&ea.values===Wa.pix?N.changedPatternRows:void 0,jt=fe();Pt.upload(jt,C.count*8,ct);let Mt=Kx(jl,C);qd(nt?{...C,pix:jt}:C,jl),ea={world:C,values:C.pix,ramps:C.ramps,rampOff:C.rampOff,patterns:C.pats,pbr:!!nt,gpu:Mt}}else if(Xa||yi||C.anim?.dynamicPatternNormals){let ct=!nt&&!Xa&&!yi&&Vn?[...new Set(Vn.map(jt=>Math.floor(jt/2)))]:void 0;Pt.upload(fe(),C.count*8,ct)}else Pt.bind()}let{colorGrade:cg}=Ns,ia=null;if(mp){ia=Ja.slice();for(let fe=0,Me=Math.min(Ci*3,Ns.grade.length);fe<Me;fe++)ia[fe]=Ns.grade[fe]}ta&&Gd(C,Vn),Ot?.textured&&me(14,xs),Ot&&(Bt||ta)&&(za.bind(9),me(8,kr)),e.disable(e.SCISSOR_TEST),e.disable(e.DEPTH_TEST),e.disable(e.CULL_FACE),e.disable(e.STENCIL_TEST),e.colorMask(!0,!0,!0,!0),e.depthMask(!0),e.blendEquation(e.FUNC_ADD),_t&&(Pe??(Pe=dh(e,n,_e,de)));let Oo=ue.bind(ft,Ze!=="baked");bt&&(Xe??(Xe=Ch(e,_e,de)));let lg=bt&&Xe.bind(bt,N.gaussianLight??C.gaussianLight),gr=_t&&{width:se,height:ce,scale:1,camera:he,clip:Wn,plane:Ee,gaussian:Oo,degree:ft.degree,range:[...he.depthRange,Br.start??1,Br.max??0],fog:Qa(C.pal[Br.c??0]??0)},ug=gr&&Pe.prepare(_t,gr);if(gr&&(Dt=!1),(Ii.length!==ul.length||Ii.some((fe,Me)=>fe!==ul[Me]))&&(Dt=!1),ul=Ii,In.size&&!be&&Ee===vt){let fe=new Set(Ii.map(Me=>Me.sceneMeshId));for(let[Me,ct]of In)fe.has(Me)||(ct.dispose(),In.delete(Me))}let oa=Qs.length||Ii.length||Sp?.length?Io:Ql,gn=Jt?.sceneMeshes?.proxyPlan(C,N.splatDepthProxies,N.splatProxyTolerance,Js.flatMap(fe=>fe.assets.depthProxies));(gn||hd)&&(Dt=!1),hd=!!gn;let jo=N.spriteSurfaces!==!1&&N.scalePreviews!==!1&&C.scalePreviews,wa,tc;if(Nn==="selective"&&!be&&(tc={mode:"center",reason:"selective-backend",splats:c.count,passes:0}),$t&&!be){let{layers:fe,maxSplats:Me,maxPixels:ct,region:jt}=$t,Mt=c.count,Lr;Ee!==vt||we||rr||aa||yt||Ar||Gl||ma||Po||Ka||va||ya||Er||Tr||gn||oa||jo||Sr||Kr?.length||Ca?.display||gr||Ys&&Q.hasPlanes||Ei?Lr="composition":Mt<2?Lr="splat-count":Mt>Me?Lr="splat-budget":Fi*zi+(Ft?se*ce:0)>ct?Lr="pixel-budget":(ie??(ie=Kh(e,{target:ke,table:_e,maxSize:de,textureUnit:me,fullscreen:Vt,program:O})),ie.prepare(C)||(Lr="no-normals")),Lr||(wa={layers:Math.min(Mt,fe),overflow:Mt>fe,region:jt},Dt=!1),tc={mode:Lr?"center":"surface",reason:Lr,splats:Mt,layers:wa?.layers??0,passes:wa?(wa.layers+Number(wa.overflow))*(Ft?2:1):0}}let wt=c.programFor({sharedContours:N.sharedContourProjection===!0&&Ft&&!wa&&!Xl&&!aa&&!yt&&!oa&&!jo&&!gr&&!gn&&!Kr?.length&&!Ca?.display&&Bs[1]<=Bs[0],pbr:!!nt,pbrSpecularSampling:nt?.specularSampling,pbrBands:nt?.hasBands,water:!!Rt,airPockets:Rt?.airPockets,layered:Rt?.layered,atlas:Rt?.atlas,portal:Ee!==vt||!!we,gaussianDegree:Oo?ft.degree:void 0,gaussianFilter:!!Pa,splatPaint:!!Ka,gaussianProxy:!!gr,depthMeshProxy:!!gn,gaussianMaterials:!!bt,coverageVote:!!va,coverageFilter:!!br?.centerMatte,surfaceOrder:!!wa,instances:!!Di,contributions:Bt&&!!Ot,masked:ta,textured:Ot?.textured,layeredGlass:Ar,engraving:ha,marks:!!ya,footprints:Ys,materialStyles:zo,facingColors:xa&&Tt,environment:yt?.media,emitterFog:!!yt?.lit,relighting:ga,optical:Pi,cutaway:!!Ei,spriteReconstruction:!!Sr});wt.bindFilterRows=br?.centerMatte?br.bindRows:void 0,wt.footprints=Ys,wt.gaussianRows=!!Oo,wt.gaussianMaterials=!!bt,wt.pbr=!!nt,e.useProgram(wt.p);let lu=C.grow??{};wt.set({...nt&&{...ou,u_pbrRowCount:C.count,u_pbrView:he.view,u_pbrReach:he.radius},u_data:0,u_bones:4,u_fine:7,u_filterRows:bu,...Oo&&{...Oo,u_eye:he.eye},...ug,...lg,...wa&&ie.uniforms,...xa&&{u_facingRows:xt,u_facingCount:xa.count,u_disabledViewColors:Jl,u_facingPattern:Lt},...Sr&&{u_spriteLod:pe,u_spriteLodCount:Sr.codes.length},...Di&&{u_instances:15},u_fineOn:+Xl,u_fpal:Ja,u_view:he.view,...zo&&{u_materialStyles:16,u_materialPatterned:Lt,u_materialStylesOn:!He},u_proj:he.projection,u_time:zt,u_scale:It,u_ortho:+he.ortho,u_motionCadence:ql,u_rainWind:Vl,u_motionWind:!!Wl&&(bn?.cadence.foliage!==void 0||bn?.cadence.cloth!==void 0),...ql&&{u_effectTimes:[Ha.foliage,Ha.cloth,Xs[0],Ha.emissive],u_waterAndRainTime:[Ha.water,Xs[1]]},...Wl&&{u_effectWind:[...Co("foliage"),...Co("cloth")]},u_emissiveWind:(Hs?.emissive??0)*Math.hypot(...Co("emissive")),...Ot&&(Bt||ta)&&{u_constraintSlots:9,u_constraintRows:8,u_constraintDefault:Ot.defaultSlot,u_constraintMap:io,u_constraintMask:oo,u_constraintLab:so,u_constraintPairs:co,u_lookSites:10,u_maskTextures:14,u_maskTime:Et,u_lookProjection:he.projection,u_lookRadius:he.radius,u_lookOrtho:+he.ortho,u_pal:Ja,u_n:Ci,u_grade:+!!ia,u_out:ia??Ja,u_toneOn:0,u_lookGrid:[se,ce]},u_arrivalPlane:Ee,u_splatPlane:Wn,...Ar&&{u_glassBoundary:13,u_glassTolerance:Pl},u_sampleWithdrawal:Rp,u_born:[N.bornAt??0,lu.rate??1,lu.fade??.5,lu.loop??0],u_detailTexture:Zd,u_detailGeometry:Bs,...Pa&&{u_gaussianFilter:[Pa.variance,+Pa.compensated+2*Pa.ray,+!!C.gaussianCloud,he.clipFar]},u_preserveSceneY:!!C.gltfParts,u_crisp:+!He,u_splatCoverage:gp,u_dilate:He?.3:.15,u_near:he.clipNear,u_paintMarker:Mi?.marker??0,u_afterimageStart:Ao,...Tp,...Dr,...ya?.uniforms,u_screenPrintOn:N.screenPrint!==!1,u_brushworkOn:N.brushwork!==!1,...Pi&&{u_optical:Mn},...ga&&{u_relight:zn},u_fog:Qa(C.pal[Br.c??0]??0),u_fogp:[Br.start??1,Br.max??0,...he.depthRange],...Ut,...yt?.uniforms,...Ei});let uu=C.gaussianHarmonics&&N[Tu],No=[...Qa(C.pal[0]),uu?0:1],hr=he.tangent,Mp=t.KIT?.procedural?.lod?.preview;if(jo&&!Mp)throw new TypeError("Scale previews need the Ink Studio KIT");let Da=jo?Mp.surfaces(jo,{view:he.view,width:se,height:ce,focal:ce/(2*hr),ortho:he.ortho,near:he.clipNear,far:he.clipFar},be||Ee!==vt?void 0:N.scalePreviewFrame):void 0,ir={depthProxy:gn,meshCodes:Sr?.meshCodes,lighting:Ca,environment:yt,view:he.view,projection:he.projection,range:[...he.depthRange,Br.start??1,Br.max??0],pbr:nt,pbrUniforms:ou,bindPbr:nt?G.bind:void 0,fog:Qa(C.pal[Br.c??0]??0),arrivalPlane:Ee,clip:Wn,section:Ei,paletteSampling:N.paletteSampling,surfaceNormals:N.surfaceNormals,semanticMipmaps:N.semanticMipmaps,scanFrame:t.KIT?.sceneMeshes?.scanFrame(N.scanDaylight,N.scanAppearance),simulationLayers:eu,anchors:ya,engraving:Lo,eye:he.eye,back:Ap,ortho:he.ortho,sceneryBlockTextures:N.sceneryBlockTextures,sceneryDeliveryFrame:be||Ee!==vt?void 0:N.sceneryDeliveryFrame,onModelingWork:N.onModelingWork,tilesetLight:Qs.some(fe=>fe.tilesetMaterials||fe.tileWraps)?te.light(C.liveSun,N.liveSun,Et)??t.SpriteSurface.tilesetLight:void 0,sun:Kr?.length||Qs.some(fe=>fe.semanticMipmaps?.some(Me=>Me.objectTexels||Me.liveLight))?te.light(C.liveSun,N.liveSun,Et):void 0};if(Ar){me(13,null);let fe=Ro?lo.filter(Me=>Ro.keep[Me]):lo;Yt(wt,zr,se,ce,{u_idx:3,u_snap:1,u_hard:0,tangent:hr,indices:fe,surfaceFrame:{...ir,lighting:void 0}}),me(13,zr.textures[0])}if(Yt(wt,Gt,Fi,zi,{u_idx:0,u_snap:+(!He&&!Ft),u_hard:0,contourStage:wt.sharedContours&&2,u_materialGridScale:Ws,background:No,tangent:hr,proxy:gr,lookGrid:Bt&&[se,ce],layeredGlass:Ar,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,spriteGrid:[se/Fi,ce/zi],surfaceFrame:ir},Ut,Rt,yt),Ft&&Yt(wt,Rr,se,ce,{u_idx:0,u_snap:1,u_hard:0,contourStage:wt.sharedContours&&3,background:No,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:ir},Ut,Rt,yt),wa){let fe=function(Me,ct,jt,Mt){let Lr=qh(wa.region,Me.width,Me.height);return ie.draw(Me,he,No,{...wa,rect:Lr},ct,qt=>{Vr.bind(),wt.gaussianRows&&ue.rebind(),wt.footprints&&Q.rebind(),wt.gaussianMaterials&&Xe.rebind(),e.useProgram(wt.p),wt.set({...qt,u_snap:jt,u_materialGridScale:Mt,u_facingGridScale:Mt,u_viewport:[Me.width,Me.height],u_focal:Me.height/(2*hr)}),c.draw()})};var e1=fe;Gt=fe(Gt,0,+(!He&&!Ft),Ws),Ft&&(Rr=fe(Rr,1,1,1))}if(tc&&N.surfaceOrderReport?.(tc),uu&&uu((Ft?Rr:Gt).framebuffer),Vs&&(Yt(wt,Ur,se,ce,{u_idx:1,u_snap:1,u_hard:0,u_gaussianNormalCutoff:Vs.cutoff,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:{...ir,index:!0}},Ut,Rt,yt),Vs.read(Ur.framebuffer)),Po&&Yt(wt,ut.coverage,se,ce,{u_idx:0,u_snap:1,u_hard:0,u_gaussianMaterialPass:!0,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:ir},Ut,Rt,yt),Ka&&(wt.set({u_splatPaintRows:Ve.bind(Ka.mask),u_splatPaintCount:Ka.mask.count}),Yt(wt,Ve.mask,se,ce,{u_idx:0,u_snap:1,u_hard:0,u_paintPass:!0,u_splatPaintPass:!0,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:ir},Ut,Rt,yt)),qn&&Yt(wt,Pr,se,ce,{u_idx:0,u_snap:1,u_hard:0,u_paintPass:!0,tangent:hr,lookGrid:Bt&&[se,ce]},Ut,Rt,yt),Ul&&Yt(wt,nr,se,ce,{u_idx:1,u_snap:+(!Ir||!He),u_hard:0,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,historyOwner:Nl,surfaceFrame:{...ir,index:!0,graphDepth:pp}}),ya&&(ya.bindSites(),Yt(wt,xe,se,ce,{u_idx:1,u_markPass:!0,u_snap:1,u_hard:0,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:{...ir,index:!0}}),_a=xe),we){we.environment=yt;let fe={u_snap:+(!He&&!Ft),u_hard:0,u_portalCoverPlane:we.plane,tangent:hr,proxy:gr&&{...gr,clip:we.plane},surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:{...ir,clip:we.plane}};Yt(wt,we.buffer,se,ce,{...fe,u_idx:2,surfaceFrame:{...fe.surfaceFrame,index:!0,portalCover:!0}}),Yt(wt,we.foreground,se,ce,{...fe,u_idx:0,portalForeground:!0},Ut,Rt,yt)}va&&Yt(wt,va.samples,se*2,ce*2,{u_snap:0,u_hard:0,u_coverageVotePass:!0,u_materialGridScale:2,tangent:hr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,spriteGrid:[.5,.5],surfaceFrame:ir});let Bi=nr,fu={u_idx:0,u_snap:1,u_hard:0,tangent:hr,proxy:gr,surfaces:oa,scaleSurfaces:Da,spriteRows:Kr,surfaceFrame:ir};if(Er){let fe={...fu,u_snap:0,u_materialGridScale:2,spriteGrid:[.5,.5]};if(Yt(wt,Ne.taps,se*2,ce*2,{...fe,background:No},Ut,Rt,yt),br.sampleDepth&&Yt(wt,br.sampleDepth,se*2,ce*2,{...fe,u_idx:1,surfaceFrame:{...ir,index:!0,graphDepth:!0}}),br.centerMatte){let Me={coverageFilter:Er,background:[1,1,1,1]};Yt(wt,br.centerMatte,se,ce,{...fu,...Me}),Yt(wt,br.tapMatte,se*2,ce*2,{...fe,...Me})}}if(Ir){let fe={...fu,u_snap:0,u_materialGridScale:2,spriteGrid:[.5,.5],surfaceFrame:{...ir,sceneryDeliveryFrame:void 0}};Ft||Yt(wt,Ir.sampleColor,se*2,ce*2,{...fe,background:No},Ut,Rt,yt),Yt(wt,Ir.sampleOwner,se*2,ce*2,{...fe,u_idx:1,surfaceFrame:{...ir,index:!0,graphDepth:!0}});let Me={...qs,source:N.livePixelBoundaryKey??qs.source,layout:C.count,output:le},ct=Ir.resolve(Ft?Rr:Gt,nr,C,Me,Ma,fp,ef(he.view,he.eye),zt,{cut:N.resetRenderHistory===!0||N.resetLivePixelBoundaries===!0,locks:Ri?.coordinates,capture:N.livePixelBoundaryFrame,highColor:Ft?Gt:void 0});({geometry:Gt,owner:nr}=ct),Ft&&(Rr=ct.contours),Vr.bind()}if(pr?.count){Qr??(Qr=R0(e,{target:ke,table:_e,program:O,maxSize:de,textureUnit:me,fullscreen:Vt,cutaway:f?.glsl,spriteLOD:te?.glsl,strandLOD:t.KIT.curveSplats.strandLod.glsl,print:Te?.print?.glsl,pbrGLSL:Jt.pbr?.glsl}));let fe={clip:Wn,section:Ei,wet:Rt,water:Ut,env:yt,layeredGlass:Ar,engraving:Lo,pbrUniforms:ou,bindPbr:ir.bindPbr,pbrSpecularSampling:nt?.specularSampling,pbrBands:nt?.hasBands,glass:Ar?zr.textures[0]:void 0,historyOwner:Nl,fog:{color:ir.fog,range:[Br.start??1,Br.max??0]},proxy:gn&&gi.prepare(ir,se,ce)};if(Qr.prepare(pr),Qr.draw(pr,Gt,Bi,he,fe),we){let Me={...fe,cover:we.plane,layeredGlass:!1,glass:void 0};Qr.draw(pr,we.buffer,Bi,he,{...Me,mode:"mask"}),Qr.draw(pr,we.foreground,Bi,he,Me)}if(_a&&(_a=Qr.anchors(pr,Bi,he,{...fe,wet:void 0,water:void 0,env:void 0,layeredGlass:!1,glass:void 0},_a)),(Gl||js)&&(nr=Qr.owner(pr,Bi,he,fe)),br?.centerMatte&&Qr.draw(pr,br.centerMatte,Bi,he,{...fe,filterMatte:!0}),Er){let Me=Mu(t.KIT,C,na,he,se*2,ce*2,{...cu,restMarks:void 0,strandLODFrame:void 0,artScale:2});if(Me.count){let ct={...fe,artScale:2,proxy:gn&&gi.prepare(ir,se*2,ce*2)};Qr.prepare(Me),Qr.draw(Me,Ne.taps,br.sampleDepth,he,ct),br.tapMatte&&Qr.draw(Me,br.tapMatte,br.sampleDepth,he,{...ct,filterMatte:!0})}}Vr.bind(),bi.bind(),Ot&&(Bt||ta)&&(za.bind(9),me(8,kr))}if(pr&&typeof N.curveFrame=="function"&&N.curveFrame({segments:pr.count,tileReferences:pr.references,peakTile:pr.peakTile,...pr.subdivision&&{subdivision:pr.subdivision},...pr.strandLod&&{strandLod:pr.strandLod}}),N[Ta]?.(C,nr.textures[0],N[Ta].depth?nr.textures[2]:void 0,he),js){let fe=rh(e,nr.framebuffer,se,ce,he.depthRange),Me=N[Qu]??0,ct=N[Rc];N.hybridDepthFrame({view:Me?"portal":ct?"reflection":"camera",reflection:ct,portalDepth:Me,width:se,height:ce,depth:fe})}e.disable(e.BLEND),Er&&Ne.finish(Gt.textures[0],br);let du=Er?Ne.filtered.textures[0]:Gt.textures[0];if(hn){let fe=ja.resolve(du,nr,qs,hn,ef(he.view,he.eye),{cut:kp,capture:typeof N.surfaceHistoryFrame=="function"});du=fe.texture,fe.report&&N.surfaceHistoryFrame(fe.report)}me(1,du),me(2,Gt.textures[1]),me(5,qn?Pr.textures[0]:Rr.textures[0]),me(6,qn?Pr.textures[1]:Rr.textures[1]),me(9,nr.textures[0]);let $n=Ye.outline===!0?{}:Ye.outline,rc=ea?.gpu,Pp=Lt?{u_idxTex:9,u_pixTex:10,u_dat:0,u_depth:2,u_tanF:hr,u_portho:+he.ortho,u_asp:he.aspect,u_pview:he.view,u_peye:he.eye,u_fpG:he.footprint,u_ptime:zt,u_shape:+(N.lightShape!==!1),u_ol:+!!$n,u_olK:$n?.k??2,u_olEps:$n?($n.eps??.6)/(C.detail||12)/(2*he.radius):0,u_olGap:$n?($n.gap??.3)/(2*he.radius):1,u_patK4:rc.kinds,u_patP:rc.params,u_rmp4:rc.ramps,u_rmpN4:rc.lens,u_detail:C.detail||12}:{};Lt&&(ml??(ml=O(U.KEY_FS)),me(15,null),Pt.bind(),Vt(ml,dt.framebuffer,se,ce,{u_pixOn:1,...Pp})),me(15,dt.textures[0]);let Cp=Lt&&Es>0&&N.edges!==!1,fg=Cp&&$d(he,C,se,ce,zt,$n,Ut,Ja,Rt,Wn,we?.plane,yt,ga,Ei),Kn=ht&&Ye.lines,Go=C.outline?.c??0,Dp={};if(ar){let fe=new Float32Array(96),Me=Math.min(24,ar.gaps?.length??0);if(Me)for(let ct=0;ct<Me;ct++)fe.set(ar.gaps[ct],ct*4);Object.assign(Dp,{u_gview:he.view,u_geye:he.eye,u_gd:ar.dir,u_gw:[...ar.at,ar.r],u_gcam:[hr*he.aspect,hr,...he.depthRange],u_gortho:+he.ortho,u_gtime:Et,u_gc:pm(ar.cols.map(ct=>C.pal[ct]),6),u_gm:+(ar.mode==="gaps"),u_gq:ar.steps??0,u_gh:fe,u_ghn:Me,u_gfl:ar.floor??-50})}wo&&(xi??(xi=O(U.COPY_FS)),qa??(qa=i0(e,{target:ke,textureUnit:me,fullscreen:Vt,copy:xi})),qa.buffer.resize(se,ce));let Ip=wo?qa.buffer.framebuffer:le,Bp=vn?da.framebuffer:Ip;ba&&(cn!==mn.flags?(sn.upload(mn.flags),cn=mn.flags):sn.bind(),Si&&sn.bind(ao));let ac,nc=Lt&&zo,Uo=Lt&&xa,ic=Lt&&ga;if(i)ac=Si?W??(W=O(tf(j({protectGaps:!0}).POST_FS))):q;else if(_a||Si||Bt||Ot||nc||Uo||ic||yt?.media&&Lt){let fe=Bt?Hb:Yb,Me=(Rt?1+Number(Rt.airPockets)+2*Number(Rt.layered)+4*Number(Rt.atlas):0)+16*Number(ta)+32*Number(Ar)+64*Number(nc)+128*+!!Ot+256*+!!yt?.media+512*Number(ic)+1024*+!!yt?.lit+2048*+!!Uo+4096*Number(Si)+8192*Number(Lt)+16384*Number(Ft)+32768*Number(qn)+65536*+!!_a;fe.has(Me)||fe.set(Me,O(j({water:!!Rt,airPockets:Rt?.airPockets,layered:Rt?.layered,atlas:Rt?.atlas,paletteConstraints:!!Ot&&!Bt,masked:ta,contributions:Bt,layeredGlass:Ar,materialStyles:nc,facingColors:Uo&&Tt,environment:!!yt?.media,emitterFog:!!yt?.lit,relighting:ic,protectGaps:Si,marks:!!_a,patternedResolve:Lt,coloredResolve:Ft,paintResolve:qn}).POST_FS)),ac=fe.get(Me),Ot&&!Bt&&(za.bind(),me(8,kr),ta&&me(7,nr.textures[1]))}else ac=Rt?Rt.post??(Rt.post=O(Rt.sources.POST_FS)):Ld(Lt||ar||C.ao||pn||ia);if(Ut&&me(11,(Ft?Rr:Gt).textures[2]),Ar){let fe=Gt.textures.length-2;me(4,Gt.textures[fe]),me(7,Gt.textures[fe+1]),me(8,zr.textures[0])}Uo&&Ua.bind(Xt),_a&&(ya.bindRules(),me(25,_a.textures[0]),me(30,_a.textures[1]));let Lp=Mo?wr.framebuffer:Bp,Op=Ka?Ve.source.framebuffer:Lp,jp=Po?ut.source.framebuffer:Op;if(Vt(ac,va?va.source.framebuffer:jp,se,ce,{...Pp,...Dp,...jd(pn),...Ut,...yt?.uniforms,u_waterMask:11,...Ar&&{u_glassBoundary:8,u_glassBack:4,u_glassThrough:7,u_glassRange:he.depthRange,u_glassProjection:he.projection},...Ot?{u_constraintSlots:4,u_constraintRows:8,u_constraintDefault:Ot.defaultSlot,u_constraintMap:io,u_constraintMask:oo,u_constraintLab:so,u_constraintPairs:co,u_constraintAnchor:gs,u_maskOwner:7}:{},..._a&&{...ya.uniforms,u_markWorld:25,u_markRest:30},u_scene:1,u_depth:2,u_crispScene:5,u_crispDepth:6,u_keyTex:15,u_pixOn:+Lt,u_keyOn:+Lt,u_sprOn:+Cp,u_paintOn:qn,...nc&&{u_materialStyles:16},...Uo&&{u_facingRows:xt,u_facingCount:xa.count,u_disabledViewColors:Jl,u_facingBones:Xt},...ic&&{u_relight:zn,u_relightFog:Qa(C.pal[Br.c??0]??0),u_relightFogRange:[Br.start??1,Br.max??0]},u_idxTex:9,...Si&&{u_detailFlags:ao},u_sprLayer:13,u_markA:+(Mo||!!dr),u_pal:Ja,u_n:Ci,u_luma:0,u_bypass:+(He||!!Tr),u_colored:+Ft,u_dither:fr*.3*(C.dither??1),u_line:Qa(C.pal[Go]??0),u_remapLine:cg&&Number.isInteger(Go)&&Go>=0&&Go<Ci?Go+1:0,u_edge:ht?(C.outline?.edge??0)/(2*he.radius):0,u_lines:+!!Kn,u_lineGap:Kn?(Kn.gap??.3)/(2*he.radius):1,u_lineK:Kn?Kn.k??.55:1,u_lineLit:Kn?Kn.lit??1.15:1,u_refract:C.refract??6,u_ao:hp,u_aor:(C.ao?.range??.4)/(2*he.radius),u_gk:ar?ar.k||.14:0,u_bars:Math.min(.45,C.anim?.bars??0),u_grade:+!!ia,...ia?{u_out:ia,u_outl:ia}:{}}),va&&va.finish(jp,se,ce,Ja,ia),Po&&ut.finish(bt,(Ft?Rr:Gt).textures[0],Op,se,ce),Ka&&Ve.finish(Ka,(Ft?Rr:Gt).textures[0],Lp,se,ce),Mo&&(ba&&sn.bind(),me(8,wr.textures[0]),me(6,Ft?Rr.textures[1]:Gt.textures[1]),Vt(Y,Bp,se,ce,{u_look:8,u_dep:6,u_keep:Ye.clean?.keep??.3,u_scopedOnly:!Cl,u_hasDetailFlags:ba,u_protectGaps:yp,u_detailOwners:ba?9:8,u_detailFlags:ba?7:8,u_detailWater:ba&&!!Ut,u_waterMask:ba&&Ut?11:8,u_lineClean:+(N.lineClean!==!1&&!!Ye.pixel)})),vn){xi??(xi=O(U.COPY_FS));let fe=(ia??Ja).subarray(0,Ci*3);Nr(Ad,fe)||(Dt=!1),Ad=fe;let Me=$x(he.projection,he.view),ct=_l&&Nr(_l,Me),jt=Na.resolve(da.textures[0],nr,qs,bs,ef(he.view,he.eye),{cut:kp||!Dt||!ct,hold:!0});me(8,jt.texture),Vt(xi,Ip,se,ce,{u_src:8}),Dt=!0,_l=Me}let pu=[...cp||[],...sg||[]],oc=[];if(Ri){let fe;Ri.coordinates.size&&(ot??(ot=p0(e,n,ke,me)),fe=ot(Ri.coordinates,nr.textures[2],he.depthRange));let Me=We.resolve(Ri,ct=>fe?.get(ct));oc=Me.pixels,N.protectedPixelsFrame?.(Me.report)}function hu(fe){!pu.length&&!oc.length||(et??(et=d0(e,n,me,Ge.pixels)),et(pu,se,ce,fe,nr.textures[2],he.depthRange,oc))}if(wo){let Me=function(){if(!fe){let qt=t.KIT.splatFrames.create(C,zt,t.KIT.M);fe=ho.projector(he,sa=>qt(sa).position())}return fe},Mt=function(qt,sa){if(dr){let{rgb:sc,...dg}=ho.apply(qt,sa,dr,C,ct);N.colorClustersFrame?.(dg),sc!==qt.rgb&&(qt={...qt,rgb:sc})}if(!wi)return qt;let Za=pl.apply(qt,sa,wi,C,{time:Et,captureSites:N.captureBoundarySites});return N.boundaryCelsFrame?.(Za.report),{...qt,rgb:Za.rgb}},Lr=function(qt,sa){if(yo&&N.shotCorrectionSurfaceFrame?.(Gn.capture(qt,sa,C,Me())),!_o)return qt.rgb;let{edits:Za,...sc}=Gn.resolve(qt,sa,_o,C,{time:Et,shotCorrectionFrame:N.shotCorrectionFrame,project:Me(),shotCorrectionHits:N.shotCorrectionHits});return N.shotCorrectionsFrame?.(sc),Gn.apply(qt.rgb,Za)};var t1=Me,r1=Mt,a1=Lr;let fe,ct=dr?.coherent&&{history:Ps,source:N.colorClusterSource??N.renderHistoryKey??qe,time:Et,project:Me(),projection:he.ortho,reset:N.resetRenderHistory||N.resetColorClusters,captureLabels:N.captureColorClusterLabels,palette:Array.from((ia??Ja).subarray(0,Ci*3))},jt=dr&&(Mo?wr:vn?da:qa.buffer);if(Un&&(pu.length||oc.length)){let qt=qa.buffer;Ms&&(po??(po=ke()),po.resize(se,ce),qa.finish(nr,jt,po.framebuffer,se,ce,(sa,Za)=>Mt(sa,Za).rgb),qt=po),hu(qt.framebuffer),qa.finish(nr,null,le,se,ce,Lr,{source:qt,depthRange:he.depthRange})}else qa.finish(nr,jt,le,se,ce,(qt,sa)=>{let Za=Mt(qt,sa);return Un?Lr(Za,sa):Za.rgb},{depthRange:Un?he.depthRange:void 0}),hu(le)}else hu(le);return e.activeTexture(e.TEXTURE0),Wa=vp,As=rr,gl=C.data,Ed=!!Tr,yi=!!Xa,xl=C.count,wd=le,kd=mn,Fd=Ti,hs=aa,mr=N.time,be||(N[bc]?.(he),N[Gi]?.(C,Gt.textures[1],he)),fg},Kd=function(C,N,se){if(!C){me(4,se);return}let{width:ce,height:le,data:ze}=C;if(ce>de||le>de)throw new RangeError("Portal aperture exceeds the WebGL texture size limit");e.activeTexture(e.TEXTURE4);let Ee=Mr[N]??(Mr[N]={texture:n.texture()});if(me(4,Ee.texture),Ee.mask===C)return;let we=e.getParameter(e.UNPACK_ALIGNMENT);e.pixelStorei(e.UNPACK_ALIGNMENT,1),e.texImage2D(e.TEXTURE_2D,0,e.R8,ce,le,0,e.RED,e.UNSIGNED_BYTE,Uint8Array.from(ze)),e.pixelStorei(e.UNPACK_ALIGNMENT,we),Ee.mask=C},mo=function(C,N,se,ce,le,ze,Ee=vt,we=0,be=!1,Je){var $r;let Ie=we<bm?N.portal:void 0,qe=we===0?N.fade??0:0;if(!Ie&&!qe)return Rs(C,N,se,ce,le,ze,Ee,void 0,be,Je);ze??(ze=or(C,N,se,ce));let at=Ie?.opening,pt=at&&mm(hm(at.from),ze),he=pt&&(ze.ortho?pt[2]>1e-7:pt[3]>1e-6);if(!he&&!qe)return Rs(C,N,se,ce,le,ze,Ee,void 0,be,Je);if(se>de||ce>de||se>ur[0]||ce>ur[1])throw new RangeError("Ink Studio frame exceeds the WebGL viewport or texture size limit");le||(e.canvas.width!==se&&(e.canvas.width=se),e.canvas.height!==ce&&(e.canvas.height=ce));let rt=be?to:nn,ft=rt.source??(rt.source=ke());ft.resize(se,ce);let Ze;if(he){Ze=($r=rt.destinations)[we]??($r[we]=ke()),Ze.resize(se,ce),rt.mask??(rt.mask=ke()),rt.foreground??(rt.foreground=ke(2)),rt.mask.resize(se,ce),rt.foreground.resize(se,ce);let Ln=kh(ze,at.camera(Or(ze)),be),{raw:nt,outline:bo,dither:On,scale:un,clean:Ma,lineClean:Pa,colored:jn,tone:Nn,edges:$t,water:ha,time:Dr,skyTime:Va,cameraTime:dr,stepAnimation:go,artDirection:wi,renderStages:zs,strictContract:xo,environment:yo,colorClusters:Gn,boundaryCels:_o,stableTransparency:Ms,resetTransparency:Un,stableDetail:wo,stable:Ps,ditherSpace:ki,engraving:Et,engravingLight:zt,screenPrint:Cs,brushwork:ko,passQuality:Ds,silhouetteProtection:To,jointPriority:Is,scalePreviews:Eo}=N,$a=Tl[we]??(Tl[we]=Vi()),Ti=El(Ie.destination,{raw:nt,outline:bo,dither:On,scale:un,clean:Ma,lineClean:Pa,colored:jn,tone:Nn,edges:$t,water:ha,time:Dr,skyTime:Va,cameraTime:dr,stepAnimation:go,artDirection:wi,renderStages:zs,strictContract:xo,environment:yo,colorClusters:Gn,boundaryCels:_o,stableTransparency:Ms,resetTransparency:Un,stableDetail:wo,stable:Ps,ditherSpace:ki,engraving:Et,engravingLight:zt,screenPrint:Cs,brushwork:ko,passQuality:Ds,silhouetteProtection:To,jointPriority:Is,scalePreviews:Eo,atmosphere:N.atmosphere,coverageAware:N.coverageAware,reflections:N.reflections,...Ie.destinationFrame,...be&&{water:!1,reflections:!1,[Rc]:N[Rc]},curveMode:Ie.destinationFrame?.curveMode??N.curveMode,curveSplats:Ie.destinationFrame?.curveSplats??N.curveSplats,curveSubdivision:Ie.destinationFrame?.curveSubdivision??N.curveSubdivision,curveLod:Ie.destinationFrame?.curveLod??N.curveLod,hybridDepthFrame:N.hybridDepthFrame,damp:!1,[Qu]:we+1},$a);mo(Ti.world,Ti.frame,se,ce,Ze.framebuffer,Ln,hm(at.to),we+1,be)}let _t=he?{buffer:rt.mask,foreground:rt.foreground,plane:pt}:void 0,bt=Rs(C,he?{...N,damp:!1}:N,se,ce,ft.framebuffer,ze,Ee,_t,be,Je),He=_t?.environment,ht=+!!He?.media+2*!!He?.lit;si.has(ht)||si.set(ht,O(H0(He?.media,He?.lit)));let fr=si.get(ht),It=ft.textures[0],Ye=he?at.mask:void 0;me(0,It),me(1,Ze?.textures[0]??It),me(2,he?rt.mask.textures[0]:It),me(5,he?rt.foreground.textures[0]:It),me(3,bt||It),Kd(Ye,we,It),Vt(fr,le,se,ce,{...He?.uniforms,u_source:0,u_destination:1,u_cover:2,u_foreground:5,u_spriteCover:3,u_hasSpriteCover:+!!bt,u_aperture:4,u_painted:+!!Ye,u_entryPlane:Ee,u_opening:he?at.shape==="ellipse"?2:1:0,u_size:[se,ce],u_fade:qe,...he?{u_origin:at.from.origin,u_right:at.from.right,u_up:at.from.up,u_normal:at.from.normal,u_half:[at.halfWidth,at.halfHeight],u_eye:ze.eye,u_portalView:ze.view,u_far:ze.clipFar,u_settings:[ze.tangent*ze.aspect,ze.tangent,+ze.ortho]}:{}}),e.activeTexture(e.TEXTURE0)},Ss=function(C,N,se,ce,le){let ze=N.composite??C.look?.composite;if(ze===void 0||ze===!1)return mo(C,N,se,ce,le);let Ee=t.KIT?.frameComposite;if(!Ee)throw new Error("Mixed-resolution frames need the Ink Studio KIT");let we=Ee.prepare(ze,se,ce,C.look?.pixelSize??1);if([we,we.world].some(({w:he,h:rt})=>he>Math.min(de,ur[0])||rt>Math.min(de,ur[1]))||we.layers.some(({w:he,h:rt})=>he>de||rt>de))throw new RangeError("Composite frame exceeds the WebGL viewport or texture size limit");let be=N.interfaceTime??N.time??C.lookSnapshot?.time??0,Je,Ie,qe={...N,...we.needsCamera&&gc(N,he=>{Je=he}),...we.needsDepth&&{[Ta]:Object.assign((he,rt,ft,Ze)=>{Ie={texture:ft,range:Ze.depthRange},N[Ta]?.(he,rt,N[Ta].depth?ft:void 0,Ze)},{depth:!0})}},at=()=>{let he=0;return Ee.layers(we,C,be,Je,e,N.time,(rt,ft)=>{var _t;return(Sl[_t=he++]??(Sl[_t]=Vo(e,t.KIT.pixelLighting,n))).draw(rt,ft)})},pt=we.needsCamera||we.layers.some(he=>he.lit)?at:at();Al??(Al=S0(e,{program:O,resources:n,target:ke,textureUnit:me,fullscreen:Vt})),Al(C,qe,we,pt,le,mo,we.needsDepth?()=>Ie:void 0)},Fs=function(C,N,se,ce,le){let ze=N.renderGrid??C.look?.renderGrid;if(ze===void 0||ze===!1)return zl(C,N,se,ce,le);let Ee=t.KIT?.renderGrid;if(!Ee)throw new Error("Tessellated grids need the Ink Studio KIT");let we=Ee.prepare(ze);if(Ee.dimensions(we,se,ce),se>Math.min(de,ur[0])||ce>Math.min(de,ur[1]))throw new RangeError("Render grid exceeds the WebGL viewport or texture size limit");Rl??(Rl=o0(e,{api:Ee,program:O,target:ke,textureUnit:me,fullscreen:Vt})),Rl(C,N,we,se,ce,le,zl)},zl=function(C,N,se,ce,le){let ze=N.renderGraph??C.look?.renderGraph,Ee=N.renderGraphCapture;if((ze===!1||ze===void 0)&&Ee===void 0)return vo?.reset(),Ss(C,N,se,ce,le);let we=t.KIT?.renderGraph;if(!we)throw new Error("Render graphs need the Ink Studio KIT");let be=we.prepare(ze,Ee);if(!be||!be.passes.length&&!be.captures.size)return vo?.reset(),Ss(C,N,se,ce,le);if(se>Math.min(de,ur[0])||ce>Math.min(de,ur[1]))throw new RangeError("Render graph exceeds the WebGL viewport or texture size limit");vo??(vo=C0(e,{api:we,program:O,resources:n,target:ke,textureUnit:me,fullscreen:Vt,maxSize:de,drawLighting(Je,Ie){return Fl??(Fl=Vo(e,t.KIT.pixelLighting,n)),Fl.draw(Je,Ie)}})),vo(C,N,be,se,ce,le,Ss)},Xd=function(C,N,se,ce,le){N=vr?.options(C,N,t.KIT.timeDomains?.frame)??{...N,time:N.time??N.t};let ze=N.renderHistoryKey??C;({world:C,frame:N}=El(C,N,eg)),ze!==C&&(N={...N,renderHistoryKey:ze});let Ee=t.KIT?.presentationTimeline?.sample(C,N.interfaceTime??N.time??C.lookSnapshot?.time??0,N);if(Ee&&(N={...N,...Ee}),N.onCompatibility){let Ie=N.gaussianColor??C.gaussianHarmonics?.colorMode??"baked",qe=Ie==="baked"?N.raw:Ie==="rgb";N.onCompatibility(vr.review(C,{...N,raw:qe}))}let we=N.inspection??C.look?.inspection;if(we===void 0||we===!1)return Fs(C,N,se,ce,le);let be=t.KIT?.inspection;if(!be)throw new Error("Target inspection needs the Ink Studio KIT");let Je=be.prepare(we);if(!Je.targets.length)return Fs(C,N,se,ce,le);Ml??(Ml=h0(e,{api:be,program:O,resources:n,target:ke,textureUnit:me,fullscreen:Vt,maxSize:de,viewportLimit:ur})),Ml(C,N,Je,se,ce,le,Fs)};var d=gd,u=Cd,m=Dd,g=Id,p=Bd,v=Ld,x=Vt,b=Od,y=jd,_=Nd,A=Gd,w=Ud,k=qd,T=Wd,R=Vd,h=Yt,E=$d,F=kl,B=El,z=Rs,M=Kd,S=mo,I=Ss,D=Fs,L=zl,P=Xd;let j=C=>_c(t.PixelLook,{packedTone:!0,...C}),U=j(),O=C=>n.program(U.POST_VS,C),q=i?O(tf(U.POST_FS)):void 0,W,Y=O(U.CLEAN_FS),K=t.ArtDirection??t.KIT?.artDirection,ae=t.KIT?.splatFootprints,te=t.KIT?.sprite?.reconstruction,pe=28,oe=29,$=30,ne,G,J,X,re,V,Z,H,Q,Se,ge,xe,ye,Te=t.KIT?.engraving,Fe=t.ArtStability??t.KIT?.artStability,Re=t.KIT?.procedural?.airflow,Oe=t.KIT?.environmentFrame;c=wc(e,{specialize:!1,sampleCoverage:s,coverageRules:o,stableDetail:l,cutaway:f?.glsl,airflow:Re,footprintGLSL:ae?.glsl,screenPrintGLSL:Te?.print?.glsl,spriteReconstructionGLSL:te?.glsl,pbrGLSL:t.KIT?.pbr?.glsl});let je=n.allocate("VertexArray"),de=e.getParameter(e.MAX_TEXTURE_SIZE),Ue=e.getParameter(e.MAX_DRAW_BUFFERS),Ce=Oi(e,n),{target:ke,table:_e,textureUnit:me}=Ce,Ne,st,tt,Ve,Ke,Xe,ut,ie,Pe,ue=ah(e,n,31,de),ee=X0(e,n,Ce,de,t),ve=f0(e,n,Ce,de,t),Le=t.KIT?.highlightCels,Ae=t.KIT?.shoreFoam,Ge=t.KIT?.nativeCelPixels,We=t.KIT?.protectedPixels,et,ot,Be=s0(e,n,Ce,de,t),De=new Map,lt=ke(2),gt=ke(2),mt=ke(),dt=ke(1,{integer:!0}),At=new Map,St=new Map,er,Kt,Ur,Ea,ua,Aa,Yr,Oa,zr,Ra,oi,eo,si=new Map,nn={destinations:[]},to={destinations:[]},Mr=[],hs,mr,ms,vs=0,Sa=0,Rn,Jr,cr,ci,li,fa,Sn,ro,wr=ke(),da=ke(),bs=Xn.prepare(!0),ja,Na,pa,ui=t.DetailBudgets??t.KIT?.detailBudgets,ao=26,Fn=t.KIT?.passQuality,vr=t.KIT?.renderContract,qr=t.KIT?.splatRelighting,Nt=t.KIT?.shotLighting,zn=21,fi=new Map,di,pi,no,hi,Mn=22,Pn,on,mi,Cn=new WeakMap,Dn=new WeakMap,sn,cn,ln,$e,xt=24,tr=new WeakMap,Xt=Mn,lr=t.SurfaceLook??t.KIT?.surface,Tt=lr?.facingColors,Wr,vi,Pr,Ga,Fa,Vr=_e(2048,0,de),Ua=_e(768,4,de),bi=_e(1536,7,de),Pt=_e(2048,10,de),Cr=n.texture(),kr,za,Zr,od,sd,cd,ld,io,oo,so,co,gs,Hb=new Map,Yb=new Map,ol,sl,xs,ud,fd,lo,cl=new WeakMap,dd=new WeakSet,Jb=0,Zb=Th(),ll=t.KIT?.procedural?.splatOrder,ys=t.KIT?.afterimages,uo=[],_s=[],In=new Map,Qb={cache:new Map,program:n.program},ul=[],fl=[],pd,gi,Qr,hd=!1,ws,md,vd,fo,bd,dl,qa,po,ho=t.KIT?.colorClusters,pl=t.KIT?.boundaryCels,hl=[],xd,yd=!1,ml,xi,vl,_d,bl,ks,Ts,Wa,gl,xl,wd,kd,Td,Ed,yi,yl,ea,Es=0,Bn=Vx,Dt=!1,_l,Ad,Rd,Sd,Fd,zd,Md,Pd,Ht,wl,_i,As,eg=Vi(),Tl=[],ur=e.getParameter(e.MAX_VIEWPORT_DIMS),Al,Rl,Sl=[],Fl,vo,Ml;return{render:Xd,dispose(){for(let C of _s)C?.dispose();for(let C of In.values())C.dispose();gi?.dispose(),H?.dispose();for(let C of uo)C?.dispose();ws?.dispose(),c.dispose(),n.dispose()}}}catch(j){throw c?.dispose(),n.dispose(),j}}function en(e,{toolkit:t,specialize:r=!0,reuseOrder:a=!0,resolve:i="auto",contextAttributes:n,input:s}={}){if(typeof e?.getContext!="function")throw new TypeError("Ink Studio needs a canvas or OffscreenCanvas");if(typeof t?.PixelLook?.glsl!="string")throw new TypeError("Pass the Ink Studio toolkit, including PixelLook, to createRenderer");if(i!=="auto"&&i!=="simple")throw new RangeError("Ink Studio WebGL resolve must be 'auto' or 'simple'");let o=e.getContext("webgl2",{...n,alpha:!1,antialias:!1,depth:!1,stencil:!1});if(!o)throw new Error("Ink Studio GPU rendering requires WebGL 2");let l={specialize:r,reuseOrder:a,simpleOnly:i==="simple"},f=vm(o,t,l),c;if(s!==void 0&&s!==!1)try{c=wn(e,{...s,toolkit:t})}catch(b){throw f.dispose(),b}let d=!1,u,m=new WeakMap,g=Vi(),p=b=>{b.preventDefault(),f=null};e.addEventListener?.("webglcontextlost",p);function v(b,y){if(!(b?.data instanceof Float32Array)||!Number.isSafeInteger(b.count)||b.count<0||b.count*16>b.data.length||!b.pal?.length)throw new TypeError("Render expects a world with packed splats, a count, and a palette");if(b.fine&&b.fine.length<b.count*12||b.pix&&b.pix.length<b.count*8)throw new RangeError("Ink Studio material data is shorter than the splat count");if(b.materialPixelStyles!=null&&(!(b.materialPixelStyles instanceof Float32Array)||b.materialPixelStyles.length<b.count*4))throw new RangeError("Ink Studio material pixel styles must cover the splat count");if(b.opticalSplats!=null&&(!(b.opticalSplats instanceof Float32Array)||b.opticalSplats.length!==b.count*12))throw new RangeError("Ink Studio optical materials must match the splat count");let _=y.instances===void 0?null:Ia(y.instances);_&&Xu(b.count,_);let A=b.count+(_?.count??0);if(y.order!==void 0&&(!(y.order instanceof Int32Array)||y.order.length!==A||y.order.some(w=>w<0||w>=A)))throw new TypeError("Draw order must contain valid Int32 splat indices");for(let[w,k]of[["changedRows",512],["changedFineRows",512],["changedPatternRows",1024]]){let T=y[w];if(T!==void 0&&(!Array.isArray(T)||T.some(R=>!Number.isInteger(R)||R<0||R>=Math.max(1,Math.ceil(b.count/k)))))throw new RangeError(w+" must contain valid "+k+"-splat row indices")}if(![y.time??y.t??0,y.bornAt??0,y.scale??1,y.dither??.35].every(Number.isFinite))throw new RangeError("Ink Studio frame parameters must be finite")}let x={...c&&{input:c},describeFrame(b,y={}){let _=t.KIT?.renderContract;if(!_)throw new Error("Frame descriptions need the Ink Studio KIT");return _.describe(b,{...y,width:y.width??y.w??y.target?.width??e.width,height:y.height??y.h??y.target?.height??e.height},t.KIT.timeDomains?.frame)},cameraPose(b,y={}){return Or(or(b,y,y.width??y.w??y.target?.width??e.width,y.height??y.h??y.target?.height??e.height))},renderStream(b,y,{place:_,portals:A=[],selected:w,assemble:k,...T}={}){if(d)throw new Error("The Ink Studio renderer has been disposed");if(typeof b?.advance!="function"||typeof k!="function")throw new TypeError("Stream rendering needs a scene stream and a world assembler");let R=T.width??T.w??T.target?.width??e.width,h=T.height??T.h??T.target?.height??e.height,{snapshot:E,camera:F}=wu(y,T,R,h),B=b.advance({place:_,camera:F,portals:A,selected:w,portalLimit:1}),z=m.get(b),M=new Map;function S({id:P,place:j,entries:U}){let O=z?.assemble===k&&z.worlds.get(P),W=O?.place===j&&U.length===O.entries.length&&U.every((Y,K)=>{let ae=O.entries[K];return ae.key===Y.key&&ae.revision===Y.revision&&ae.value===Y.value})?O.world:k(j,U);if(W?.count>U.reduce((Y,K)=>Y+K.splats,0))throw new RangeError("Assembled scene exceeds its packed splat budget");return M.set(P,{place:j,entries:U,world:W}),W}let I=S(B.views[0]),D=B.views[1],L=D?.entries.length?{opening:D.opening,destination:S(D)}:void 0;return x.render(I,{...T,cameraSnapshot:E,portal:L}),m.set(b,{assemble:k,worlds:M}),{world:I,portal:L,scene:B}},render(b,y={}){if(d)throw new Error("The Ink Studio renderer has been disposed");if(o.isContextLost())throw new Error("The Ink Studio WebGL context is lost");if(v(b,y),y.onCompatibility!==void 0&&(typeof y.onCompatibility!="function"||!t.KIT?.renderContract))throw new TypeError("Frame review needs an onCompatibility callback and the Ink Studio KIT");let _=y.portal,A=b;for(let B=0;_&&B<bm;B++){let{source:z,destination:M,opening:S,destinationFrame:I={}}=_;if(z&&z!==A||typeof S?.camera!="function"||!S.from||!S.to)throw new TypeError("Expected an oriented portal view for the rendered world");v(M,I),A=M,_=I.portal}if(y.fade!==void 0&&(!Number.isFinite(y.fade)||y.fade<0||y.fade>1))throw new RangeError("Scene fade opacity must be in [0, 1]");let w=Array.isArray(y.target)||ArrayBuffer.isView(y.target)?void 0:y.target,k=y.width??y.w??w?.width??e.width,T=y.height??y.h??w?.height??e.height,R=w?.framebuffer??null;if(w&&(k!==w.width||T!==w.height||!R||!o.isFramebuffer(R)))throw new TypeError("Draw target must match the frame size and use the renderer WebGL context");if(!Number.isSafeInteger(k)||!Number.isSafeInteger(T)||k<1||T<1)throw new RangeError("Ink Studio frame width and height must be positive integers");f??(f=vm(o,t,l));let h,E,F=y.renderGraphCapture===void 0&&y.effectPixel===void 0?y:{...y,...y.renderGraphCapture!==void 0&&{[Du]:B=>{h=B}},...y.effectPixel!==void 0&&{[Iu]:B=>{E=B}}};return f.render(b,F,k,T,R),u?.world===b&&(y.changedRows?.length!==0||b.anim?.bones?.length)&&(u=void 0),y.effectPixel===void 0?h:{effectPixel:E,...h&&{passes:h}}},inspectEffectPixel(b,y,_={}){let A=x.render(b,{..._,inspection:!1,renderGrid:!1,effectPixel:y});if(!A.effectPixel?.passes.length)throw new RangeError("Effect inspection needs a visible material-response render graph");return A.effectPixel},captureTurntable(b,y){if(d)throw new Error("The Ink Studio renderer has been disposed");if(o.isContextLost())throw new Error("The Ink Studio WebGL context is lost");return Lh(o,x.render,b,y)},pick(b,y,_={}){if(d)throw new Error("The Ink Studio renderer has been disposed");v(b,_);let A=t.KIT?.procedural?.contributions?.create;if(!A)throw new Error("Contribution picking needs the Ink Studio KIT");let w=t.KIT?.viewPoses;if(_.viewPoses!==!1&&w?.forWorld(b)?.active){let U=or(b,_,_.width??_.target?.width??e.width,_.height??_.target?.height??e.height);b=w.frame(b,{...Or(U),ortho:U.ortho})}let k=_.instances,T=k&&Ia(k).revision,R=_.time??_.t??b.lookSnapshot?.time??0,h=_.sampleWithdrawal??b.sampleWithdrawal??0,E=_.splatCoverage??b.look?.splatCoverage,F=b.materialPixelStyles,B=(_.splatFootprints??b.look?.splatFootprints)!==!1,z=b.dataMarks?.snapshot(),M=_.reconstruction??b.look?.reconstruction,S=M===void 0||M===!1?void 0:JSON.stringify(M);if(u?.world!==b||u.data!==b.data||u.count!==b.count||u.opticalSplats!==b.opticalSplats||u.group!==k||u.revision!==T||u.withdrawal!==h||u.footprintEnabled!==B||u.footprints!==b.splatFootprints||u.splatCoverage!==E||u.materialStyles!==F||u.marks!==z||u.reconstruction!==S||u.time!==R&&(S!==void 0||b.moving?.length||b.grow||b.anim?.bones)){let U=k?g(b,k,_.changedRows).world:b;S!==void 0&&(U=gm(t,U,_,M));let O=A(U,{time:R,sampleWithdrawal:h,splatCoverage:E,cutaway:!1,splatFootprints:B});u={world:b,data:b.data,count:b.count,opticalSplats:b.opticalSplats,group:k,revision:T,time:R,withdrawal:h,reconstruction:S,splatCoverage:E,materialStyles:F,marks:z,footprints:b.splatFootprints,footprintEnabled:B,picker:O}}let I=t.KIT.cutaway?.prepare(y?.cutaway??_.cutaway??b.look?.cutaway),D=y?.camera;if(I?.range&&!D){let U=or(b,_,_.width??_.target?.width??e.width,_.height??_.target?.height??e.height);D={...Or(U),setback:U.setback}}let L=y?.footprintView;if(B&&!L&&(b.splatFootprints||k&&Ia(k).hasSplatFootprints)){let U=_.width??_.target?.width??e.width,O=_.height??_.target?.height??e.height;L={...or(b,_,U,O),width:U,height:O,variance:_.raw?.3:.15,snap:!_.raw&&!_.colored}}let P=t.KIT?.sprite?.reconstruction,j={water:_.water!==!1,...y,meshes:_.meshes!==!1&&y?.meshes!==!1,brickMeshes:_.brickMeshes!==!1&&y?.brickMeshes!==!1,cutaway:I,camera:D,footprintView:L};if(b.reliefLOD!==void 0&&j.meshes){let U=_.width??_.target?.width??e.width,O=_.height??_.target?.height??e.height,q=or(b,_,U,O);j.additionalMeshes=t.KIT.procedural.lod.relief.frame(b,_,{view:q.view,width:U,height:O,focal:q.projection[5]*O*.5,ortho:q.ortho,near:q.clipNear,far:q.clipFar,setback:q.setback})}if(b.spriteReconstruction&&P){let U=_.width??_.target?.width??e.width,O=_.height??_.target?.height??e.height,q=or(b,_,U,O),{eye:W,back:Y}=Or(q),K=P.resolve(b,{eye:W,back:Y,ortho:q.ortho,focal:q.projection[5]*O*.5,setback:q.setback,time:R,mode:_.spriteReconstruction,impostorBlend:_.impostorBlend,protectedLOD:_.protectedLOD});if(K?.mask){let{projection:ae,view:te}=q,pe=([G,J,X])=>-(te[2]*G+te[6]*J+te[10]*X+te[14]),oe=([G,J,X])=>{let re=q.ortho?1:pe([G,J,X]);return re<=0?null:[(te[0]*G+te[4]*J+te[8]*X+te[12])*ae[0]/re*U*.5+U*.5,(te[1]*G+te[5]*J+te[9]*X+te[13])*ae[5]/re*O*.5+O*.5]},$=G=>pe(G)>=q.clipNear&&(!I||t.KIT.cutaway.margin(I,...G,pe(G)-q.setback)>=0),ne=y?.accept;j.accept=G=>{let J=G.kind==="mesh"?K.mask.meshCodes.get(G.mesh):K.mask.codes[G.index],X=J&&oe(G.point);return(!J||X&&P.geometry(J,...X))&&(!ne||ne(G))},j.extraHits=G=>P.hits(K,{...G,pixelAt:oe,clip:$})}}return u.picker.ray(j)},dispose(){if(!d){d=!0,m=new WeakMap;try{c?.dispose()}finally{f?.dispose(),e.removeEventListener?.("webglcontextlost",p)}}}};return x}var xm=`#version 300 es
out vec2 v_uv;
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  v_uv = p;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}`,Xx=`#version 300 es
precision highp float;
precision highp int;
in vec2 v_uv;
out vec4 outColor;
uniform sampler2D u_from, u_to, u_mask;
uniform vec2 u_size;
uniform vec4 u_color;
uniform vec2 u_anchor, u_direction;
uniform float u_progress, u_phase, u_time, u_value;
uniform float u_cells, u_bands, u_steps, u_strength, u_seed, u_softness, u_width;
uniform int u_fromCover, u_toCover, u_hasMask;
uniform int u_fromFlip, u_toFlip, u_maskFlip;
vec2 oriented(vec2 uv, int flip) { return vec2(uv.x, flip != 0 ? 1.0 - uv.y : uv.y); }
vec4 sourceFrom(vec2 uv) {
  return u_fromCover != 0 ? u_color : texture(u_from, clamp(oriented(uv, u_fromFlip), 0.0, 1.0));
}
vec4 sourceTo(vec2 uv) {
  return u_toCover != 0 ? u_color : texture(u_to, clamp(oriented(uv, u_toFlip), 0.0, 1.0));
}
float maskAt(vec2 uv) {
  vec4 value = texture(u_mask, clamp(oriented(uv, u_maskFlip), 0.0, 1.0));
  return value.r * value.a;
}
float hash(vec2 v) {
  uvec2 bits = uvec2(ivec2(v)) + uvec2(uint(u_seed), uint(u_seed) * 11u);
  uint n = (bits.x * 1664525u + bits.y * 1013904223u) ^ 2246822519u;
  n = (n ^ (n >> 16u)) * 2246822519u;
  n = (n ^ (n >> 13u)) * 3266489917u;
  return float(n >> 8u) / 16777216.0;
}
float luma(vec3 color) { return dot(color, vec3(0.299, 0.587, 0.114)); }
float reveal(float rank) {
  if (u_value <= 0.0) return 0.0;
  if (u_value >= 1.0) return 1.0;
  return u_softness > 0.0
    ? smoothstep(rank - u_softness, rank + u_softness, u_value)
    : step(rank, u_value);
}
vec4 swapAt(vec2 uv, float rank) { return mix(sourceFrom(uv), sourceTo(uv), reveal(rank)); }
vec2 metric(vec2 uv) { return uv * u_size / min(u_size.x, u_size.y); }
vec2 grid() { return max(vec2(1.0), floor(u_size / u_cells)); }
float axisRank(vec2 uv, vec2 dir) {
  float bounds = abs(dir.x) + abs(dir.y);
  return bounds > 0.0 ? 0.5 + dot(uv - 0.5, dir) / bounds : uv.x;
}
float aperture(vec2 uv, bool diamond) {
  vec2 q = abs(metric(uv - u_anchor));
  vec2 limit = metric(max(u_anchor, 1.0 - u_anchor));
  return diamond ? (q.x + q.y) / max(0.001, limit.x + limit.y) : length(q) / max(0.001, length(limit));
}
`,rf={mix:"return mix(sourceFrom(uv), sourceTo(uv), u_value);",stepped:"return mix(sourceFrom(uv), sourceTo(uv), floor(u_value * u_steps) / u_steps);",silhouette:`
    vec4 a = sourceFrom(uv), b = sourceTo(uv);
    float subject = u_hasMask != 0 ? maskAt(uv) : smoothstep(0.30, 0.64, luma(a.rgb));
    vec4 shade = vec4(mix(a.rgb * 0.27, u_color.rgb, 0.18), a.a);
    vec4 held = mix(b, shade, subject);
    return u_value < 0.58 ? mix(a, held, u_value / 0.58) : mix(held, b, (u_value - 0.58) / 0.42);`,light:`
    vec4 a = sourceFrom(uv), b = sourceTo(uv);
    float local = 1.0 - smoothstep(u_width * 0.35, u_width, length(metric(uv - u_anchor)));
    float lamp = u_hasMask != 0 ? maskAt(uv) : local;
    float fade = mix(min(1.0, u_value / 0.55), max(0.0, (u_value - 0.78) / 0.22), lamp);
    return mix(a, b, fade);`,slit:"return swapAt(uv, abs(uv.y - u_anchor.y) / max(u_anchor.y, 1.0 - u_anchor.y));",eyelid:`
    float x = (uv.x - u_anchor.x) / max(u_anchor.x, 1.0 - u_anchor.x);
    float curve = mix(1.0, sqrt(max(0.0, 1.0 - x * x)), u_strength);
    float y = (uv.y - u_anchor.y) / max(u_anchor.y, 1.0 - u_anchor.y);
    return swapAt(uv, abs(y + u_direction.y * (1.0 - u_value) * 0.15) / max(0.04, curve));`,upperLid:`
    float x = (uv.x - u_anchor.x) * 2.0;
    return swapAt(uv, uv.y + u_strength * x * x * (1.0 - u_value) * 0.25);`,squint:`
    float x = (uv.x - u_anchor.x) * 2.0;
    float y = abs(uv.y - u_anchor.y) / max(u_anchor.y, 1.0 - u_anchor.y);
    float open = reveal(y / max(0.12, 1.0 - x * x * u_strength));
    vec4 image = sourceTo(uv);
    float glare = clamp(u_width, 0.0, 1.0);
    return mix(sourceFrom(uv), vec4(mix(image.rgb, vec3(1.0), glare), image.a), open);`,circle:"return swapAt(uv, aperture(uv, false));",diamond:"return swapAt(uv, aperture(uv, true));",faint:`
    vec2 center = u_anchor + u_direction * (1.0 - u_value) * u_strength;
    vec2 delta = metric(uv - center);
    delta.y *= 1.75;
    return swapAt(uv, length(delta) / length(metric(vec2(1.0, 1.75))));`,split:"return swapAt(uv, abs(uv.x - u_anchor.x) / max(u_anchor.x, 1.0 - u_anchor.x));",wipe:"return swapAt(uv, axisRank(uv, u_direction));",stairs:`
    vec2 stepped = vec2(uv.x, (floor(uv.y * u_bands) + 0.5) / u_bands);
    return swapAt(uv, axisRank(stepped, u_direction));`,clock:`
    vec2 delta = metric(uv - u_anchor);
    float angle = atan(delta.x, delta.y) / 6.28318530718;
    return swapAt(uv, fract(angle * sign(u_direction.x) + u_width));`,blinds:`
    float stripe = uv.y * u_bands;
    return swapAt(uv, (mod(floor(stripe), 2.0) + fract(stripe)) * 0.5);`,door:`
    float x = axisRank(uv, u_direction);
    float edge = u_value * (1.0 + u_width);
    if (u_value <= 0.0) return sourceFrom(uv);
    if (u_value >= 1.0) return sourceTo(uv);
    if (x < edge - u_width) return sourceTo(uv);
    if (x < edge) {
      float jamb = (x - edge + u_width) / max(0.001, u_width);
      if (u_hasMask != 0) {
        vec4 panel = texture(u_mask, oriented(vec2(jamb, uv.y), u_maskFlip));
        return mix(sourceFrom(uv), panel, panel.a);
      }
      return vec4(u_color.rgb * (jamb < 0.16 || jamb > 0.84 ? 1.15 : 0.65), 1.0);
    }
    return sourceFrom(uv);`,checker:`
    vec2 tile = floor(uv * grid());
    return swapAt(uv, (mod(tile.x + tile.y, 2.0) + hash(tile)) * 0.5);`,random:"return swapAt(uv, (floor(hash(floor(uv * grid())) * u_steps) + 0.5) / u_steps);",flood:`
    vec2 size = grid(), tile = floor(uv * size), center = floor(u_anchor * size);
    float radius = length((tile - center) / size);
    float total = length(max(u_anchor, 1.0 - u_anchor));
    return swapAt(uv, min(0.995, 0.84 * radius / total + 0.16 * hash(tile)));`,spiral:`
    float size = max(3.0, floor(min(u_size.x, u_size.y) / u_cells));
    size = 2.0 * floor(size * 0.5) + 1.0;
    vec2 tile = floor(uv * size) - floor(size * 0.5);
    float ring = max(abs(tile.x), abs(tile.y));
    float offset = tile.y == ring ? tile.x + ring :
      tile.x == ring ? 3.0 * ring - tile.y :
      tile.y == -ring ? 5.0 * ring - tile.x : 7.0 * ring + tile.y;
    float side = 2.0 * ring + 1.0;
    float index = side * side - 1.0 - offset;
    return swapAt(uv, 1.0 - (index + 0.5) / (size * size));`,scan:"return swapAt(uv, (floor((1.0 - uv.y) * u_size.y) + 0.5) / u_size.y);",pixel:`
    if (u_value <= 0.0) return sourceFrom(uv);
    if (u_value >= 1.0) return sourceTo(uv);
    float block = 1.0 + floor(max(0.0, sin(u_value * 3.14159265359)) * (u_cells - 1.0));
    vec2 coord = (floor(uv * u_size / block) + 0.5) * block / u_size;
    return u_value < 0.5 ? sourceFrom(coord) : sourceTo(coord);`,dither:`
    ivec2 pt = ivec2(floor(uv * u_size / u_cells));
    const float bayer[16] = float[16](0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0,
      3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0);
    float rank = (bayer[(pt.x & 3) + (pt.y & 3) * 4] + 0.5) / 16.0;
    return swapAt(uv, rank);`,colors:`
    vec4 a = sourceFrom(uv);
    float brightness = u_direction.x < 0.0 ? 1.0 - luma(a.rgb) : luma(a.rgb);
    vec3 quant = floor(a.rgb * 7.999);
    float bucket = floor(brightness * (u_steps - 1.0)) + 0.76 * hash(quant.rg + vec2(17.0, 7.0) * quant.b);
    return mix(a, sourceTo(uv), reveal((bucket + 0.12) / u_steps));`,strips:`
    float band = mod(floor(uv.y * u_bands), 2.0);
    float x = uv.x + (band * 2.0 - 1.0) * u_value;
    return x < 0.0 || x >= 1.0 ? sourceTo(uv) : sourceFrom(vec2(x, uv.y));`,columnMelt:`
    if (u_value <= 0.0) return sourceFrom(uv);
    if (u_value >= 1.0) return sourceTo(uv);
    vec2 pixel = floor(gl_FragCoord.xy) + 0.5;
    vec2 center = pixel / u_size;
    float arrival, stick;
    if (u_hasMask != 0) {
      int strips = textureSize(u_mask, 0).x;
      int strip = (2 * int(pixel.x) + 1) * strips / (2 * int(u_size.x));
      vec4 authored = texelFetch(u_mask, ivec2(strip, 0), 0);
      arrival = authored.r;
      stick = authored.b;
    } else {
      float strip = floor(pixel.x / max(1.0, floor(u_cells + 0.5)));
      arrival = hash(vec2(strip, 3.0));
      stick = hash(vec2(strip, 19.0)) > 0.82 ? 0.62 : 0.0;
    }
    float start = 0.60 * arrival;
    float phase = clamp((u_value - start) / (1.0 - start), 0.0, 1.0);
    float slip = 0.14 * stick;
    float holdTime = 0.52 * stick;
    float sag = 0.10 * stick;
    float fall = max(0.0, (phase - slip - holdTime) / (1.0 - slip - holdTime));
    float distance = phase < slip ? sag * phase / slip : sag + (1.0 - sag) * fall * fall;
    float drop = floor(u_size.y * distance + 0.5);
    if (u_size.y - pixel.y < drop) return sourceTo(center);
    return sourceFrom(vec2(center.x, (pixel.y + drop) / u_size.y));`,rush:`
    float lane = floor(uv.y * u_bands);
    float speed = 0.55 + hash(vec2(lane, 27.0)) * 0.65;
    float x = uv.x + u_value * speed * 1.9;
    vec4 base = x >= 1.0 ? sourceTo(uv) : sourceFrom(vec2(x, uv.y));
    float streak = step(0.65, hash(vec2(lane, 12.0))) * step(0.82, fract(x * 3.0));
    return mix(base, vec4(vec3(0.86, 0.91, 1.0), 1.0), streak * sin(u_value * 3.14159265) * u_strength);`,exposure:`
    vec4 a = sourceFrom(uv);
    vec3 bright = min(vec3(1.0), a.rgb * (1.0 + 3.0 * u_value));
    return mix(vec4(bright, a.a), sourceTo(uv), u_value * u_value);`,palette:`
    vec4 a = sourceFrom(uv);
    vec3 shadow = vec3(0.10, 0.06, 0.27), light = vec3(0.92, 0.57, 0.76);
    float level = floor(luma(a.rgb) * u_steps) / u_steps;
    vec3 shifted = mix(shadow, light, level);
    shifted = mix(shifted, u_color.rgb, 0.24);
    return vec4(mix(a.rgb, shifted, u_value * u_strength), a.a);`,era:`
    float band = floor(uv.y * u_bands);
    float rank = (mod(band, 2.0) + uv.y) * 0.5;
    return swapAt(uv, rank);`,threat:`
    vec4 a = sourceFrom(uv), b = sourceTo(uv);
    float local = 1.0 - smoothstep(u_width * 0.75, u_width, length(metric(uv - u_anchor)));
    float subject = u_hasMask != 0 ? maskAt(uv) : local;
    float holdThreat = (1.0 - smoothstep(0.50, 1.0, u_value)) * subject;
    float visible = 1.0 - reveal(1.0 - aperture(uv, false));
    return mix(b, a, max(visible, holdThreat));
  `,afterimage:`
    vec4 ghost = sourceFrom(uv), destination = sourceTo(uv);
    float mask = u_hasMask != 0 ? maskAt(uv) : 1.0 - smoothstep(u_width * 0.55, u_width, length(metric(uv - u_anchor)));
    return mix(destination, ghost, mask * (1.0 - u_value) * u_strength);`,ripple:`
    if (u_value <= 0.0) return sourceFrom(uv);
    if (u_value >= 1.0) return sourceTo(uv);
    float q = axisRank(uv, u_direction), wave = q - u_value;
    float displaced = sin(wave * u_bands) * exp(-abs(wave) * 16.0) * u_strength * sin(u_value * 3.14159265);
    vec2 at = uv - vec2(u_direction.y, -u_direction.x) * displaced;
    return mix(sourceFrom(at), sourceTo(at), reveal(q));`,ink:`
    vec2 q = metric(uv), extent = metric(vec2(1.0));
    float distance = 2.0;
    for (int i = 0; i < 8; ++i) {
      vec2 pt = vec2(hash(vec2(i, 1)), hash(vec2(i, 2))) * extent;
      if (i == 0) pt = metric(u_anchor);
      distance = min(distance, length((q - pt) / extent) * (0.72 + 0.52 * hash(vec2(i, 3))));
    }
    float ragged = hash(floor(uv * u_size / u_cells)) * 0.105;
    return swapAt(uv, clamp(distance * 1.43 + ragged, 0.002, 0.998));`},ym=Object.freeze(Object.keys(rf));function af({source:e,uniforms:t=""}){return Xx+`
`+t+`
vec4 transition(vec2 uv) {
`+e+`
}
void main() { outColor = transition(v_uv); }
`}function nf(e){return Object.hasOwn(rf,e)?af({source:rf[e]}):void 0}var Hx={u_color:[0,0,0,1],u_anchor:[.5,.5],u_direction:[1,0],u_cells:8,u_bands:12,u_steps:6,u_strength:.65,u_seed:27,u_softness:0,u_width:.19},_m={fragment1:"from",fragment2:"to"},wm=/^[_a-zA-Z][_a-zA-Z0-9]*$/,Yx=new Set(["u_from","u_to","u_mask"]),Sc=e=>e.activeTexture(e.TEXTURE0);function $i(e,{contextAttributes:t}={}){let r=typeof e?.getContext=="function"?e.getContext("webgl2",{alpha:!1,antialias:!1,...t}):e;if(typeof r?.createVertexArray!="function"||typeof r?.texStorage2D!="function")throw new Error("Ink Studio transitions require a canvas with WebGL 2 or a WebGL 2 context");let a=r.canvas,i=new Map,n=new Map,s=new Map,o=new Map,l,f,c,d=!1;function u(){if(d)throw new Error("The Ink Studio transition composer has been disposed");if(r.isContextLost())throw new Error("The Ink Studio WebGL context is lost")}function m(h){if(h){for(let E of n.values())E.resources.dispose();for(let E of i.values())E.upload&&E.texture&&r.deleteTexture(E.texture);for(let E of o.values())E.resources?.dispose();l?.dispose()}n.clear();for(let E of i.values())E.texture=null;for(let E of o.values())E.resources=E.buffer=null;l=f=c=null}let g=h=>{h.preventDefault(),m(!1)};a.addEventListener?.("webglcontextlost",g);function p(h,E,F=!0){let B=r.getParameter(r.MAX_TEXTURE_SIZE),[z,M]=F?r.getParameter(r.MAX_VIEWPORT_DIMS):[B,B];if(!Number.isInteger(h)||!Number.isInteger(E)||h<1||E<1||h>Math.min(B,z)||E>Math.min(B,M))throw new RangeError("Transition dimensions must fit the WebGL limits")}function v(h){if(u(),!o.has(h.target))throw new Error("The Ink Studio transition target has been disposed");if(!h.buffer){h.resources=sr(r);try{Sc(r),h.buffer=Oi(r,h.resources).target(),h.buffer.resize(h.width,h.height)}catch(E){throw h.resources.dispose(),h.resources=h.buffer=null,E}}return h.buffer}function x(h,E){u(),p(h,E);let F={width:h,height:E},B=F.target={get width(){return F.width},get height(){return F.height},get framebuffer(){return v(F).framebuffer},get texture(){return v(F).textures[0]},resize(z,M){u(),p(z,M),v(F).resize(z,M),F.width=z,F.height=M},dispose(){F.resources?.dispose();for(let[z,M]of i)M.target===B&&i.delete(z);o.delete(B)}};return o.set(B,F),B}function b(h,E){r.activeTexture(r.TEXTURE0+h),r.bindTexture(r.TEXTURE_2D,E)}function y(h){let{input:E}=h;Sc(r);let F=r.createTexture();if(!F)throw new Error("Could not allocate a WebGL transition source");r.bindTexture(r.TEXTURE_2D,F);let B=h.filter==="nearest"?r.NEAREST:r.LINEAR;r.texParameteri(r.TEXTURE_2D,r.TEXTURE_MIN_FILTER,B),r.texParameteri(r.TEXTURE_2D,r.TEXTURE_MAG_FILTER,B),r.texParameteri(r.TEXTURE_2D,r.TEXTURE_WRAP_S,r.CLAMP_TO_EDGE),r.texParameteri(r.TEXTURE_2D,r.TEXTURE_WRAP_T,r.CLAMP_TO_EDGE);let z=[[r.UNPACK_ALIGNMENT,1],[r.UNPACK_FLIP_Y_WEBGL,!1],[r.UNPACK_PREMULTIPLY_ALPHA_WEBGL,!1],[r.UNPACK_COLORSPACE_CONVERSION_WEBGL,r.NONE],[r.UNPACK_ROW_LENGTH,0],[r.UNPACK_SKIP_PIXELS,0],[r.UNPACK_SKIP_ROWS,0]],M=z.map(([I])=>r.getParameter(I)),S=r.getParameter(r.PIXEL_UNPACK_BUFFER_BINDING);r.bindBuffer(r.PIXEL_UNPACK_BUFFER,null);try{for(let[I,D]of z)r.pixelStorei(I,D);return h.raw?r.texImage2D(r.TEXTURE_2D,0,r.RGBA8,E.width,E.height,0,r.RGBA,r.UNSIGNED_BYTE,E.data):r.texImage2D(r.TEXTURE_2D,0,r.RGBA8,r.RGBA,r.UNSIGNED_BYTE,E),F}catch(I){throw r.deleteTexture(F),I}finally{for(let I=0;I<z.length;I++)r.pixelStorei(z[I][0],M[I]);r.bindBuffer(r.PIXEL_UNPACK_BUFFER,S)}}function _(h){let E=i.get(h);return E?.upload&&E.texture&&r.deleteTexture(E.texture),i.delete(h)}function A(h,E,{origin:F,filter:B="nearest"}={}){if(u(),typeof h!="string"||!h||h==="cover")throw new TypeError("Specify a named transition source other than the reserved cover");if(E==null)return _(h);if(F!==void 0&&F!=="top-left"&&F!=="bottom-left")throw new RangeError("A transition source origin is top-left or bottom-left");if(B!=="nearest"&&B!=="linear")throw new RangeError("A transition source filter is nearest or linear");let z;if(o.has(E))z={target:E,flip:+(F==="top-left")};else if(E.texture!==void 0){if(!r.isTexture(E.texture))throw new TypeError("Use a texture from the transition composer context");z={texture:E.texture,flip:+(F==="top-left")}}else{let M=E.data!==void 0,S=E.videoWidth??E.naturalWidth??E.displayWidth??E.width,I=E.videoHeight??E.naturalHeight??E.displayHeight??E.height;if(p(S,I,!1),M&&(!(E.data instanceof Uint8Array||E.data instanceof Uint8ClampedArray)||E.data.length!==S*I*4))throw new TypeError("Raw transition sources require width \xD7 height \xD7 4 RGBA bytes");z={input:E,upload:!0,raw:M,filter:B,flip:+(F!=="bottom-left")},z.texture=y(z)}_(h),i.set(h,z)}function w(h,E=!1){if(h==="cover")return{texture:f,flip:0};let F=i.get(h)??(Object.hasOwn(_m,h)?i.get(_m[h]):void 0);if(!F&&E)return{texture:f,flip:0};if(!F)throw new Error("Missing transition source "+h);if(F.target)return{texture:F.target.texture,flip:F.flip,exists:!0};if(F.upload&&(F.texture??(F.texture=y(F))),!F.texture)throw new Error("Set transition source "+h+" again after context restoration");return{texture:F.texture,flip:F.flip,exists:!0}}function k(h){n.get(h)?.resources.dispose(),n.delete(h)}function T(h){if(!n.has(h)){let E=s.get(h)??nf(h);if(!E)throw new RangeError("Unknown transition shader "+h);let F=sr(r);try{n.set(h,{resources:F,program:F.program(xm,E)})}catch(B){throw F.dispose(),new Error("Transition shader "+h+": "+B.message,{cause:B})}}return n.get(h).program}function R(h,{target:E=null,width:F=E?.width??a.width,height:B=E?.height??a.height,uniforms:z={}}={}){if(u(),typeof h?.shader!="string"||![h.value,h.phase,h.progress,h.time].every(Number.isFinite))throw new TypeError("Draw expects a frame from a sampled transition");if(p(F,B),E&&(F!==E.width||B!==E.height))throw new RangeError("Transition draw dimensions must match the target");let M=E?.framebuffer??null;if(E&&!r.isFramebuffer(M))throw new TypeError("Transition target must use a framebuffer on the same WebGL context");if(!l){l=sr(r);try{Sc(r),f=l.texture(),r.texStorage2D(r.TEXTURE_2D,1,r.RGBA8,1,1),c=l.allocate("VertexArray")}catch(j){throw l.dispose(),l=f=c=null,j}}let S=T(h.shader),I=[w(h.from),w(h.to),w(h.mask,!0)],D={},L=Object.entries(h.samplers??{});if(L.length+3>r.getParameter(r.MAX_TEXTURE_IMAGE_UNITS))throw new RangeError("Transition shader uses too many texture units");for(let[j,U]of L){let{source:O,flipUniform:q}=typeof U=="string"?{source:U}:U;if(!wm.test(j)||Yx.has(j)||q!==void 0&&!wm.test(q))throw new TypeError("Invalid custom transition sampler "+j);let W=w(O);D[j]=I.length,q&&(D[q]=W.flip),I.push(W)}if(E||(a.width!==F&&(a.width=F),a.height!==B&&(a.height=B)),r.bindFramebuffer(r.FRAMEBUFFER,M),E){let j=E.texture??r.getFramebufferAttachmentParameter(r.FRAMEBUFFER,r.COLOR_ATTACHMENT0,r.FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);if(I.some(U=>U.texture===j))throw new Error("A transition cannot sample its draw target")}r.viewport(0,0,F,B),r.disable(r.BLEND),r.disable(r.CULL_FACE),r.disable(r.DEPTH_TEST),r.disable(r.STENCIL_TEST),r.disable(r.SCISSOR_TEST),r.disable(r.RASTERIZER_DISCARD),r.colorMask(!0,!0,!0,!0),I.forEach((j,U)=>{r.bindSampler(U,null),b(U,j.texture)}),r.bindVertexArray(c),r.useProgram(S.p),S.set({...Hx,...h.uniforms,...z,...D,u_from:0,u_to:1,u_mask:2,u_size:[F,B],u_fromCover:+(h.from==="cover"),u_toCover:+(h.to==="cover"),u_hasMask:+!!I[2].exists,u_fromFlip:I[0].flip,u_toFlip:I[1].flip,u_maskFlip:I[2].flip,u_progress:h.progress,u_phase:h.phase,u_time:h.time,u_value:h.value});let P=r.isEnabled(r.DITHER);r.disable(r.DITHER),r.drawArrays(r.TRIANGLES,0,3),P&&r.enable(r.DITHER),Sc(r)}return{setSource:A,removeSource:_,createTarget:x,draw:R,registerShader(h,E){if(u(),typeof h!="string"||!h||nf(h))throw new TypeError("Use a new name for a custom transition shader");if(typeof E?.source!="string"||!E.source.trim()||E.uniforms!==void 0&&typeof E.uniforms!="string")throw new TypeError("A custom transition shader requires a GLSL body and optional uniform declarations");k(h),s.set(h,af(E))},unregisterShader(h){return u(),s.delete(h)?(k(h),!0):!1},dispose(){d||(d=!0,m(!r.isContextLost()),i.clear(),o.clear(),s.clear(),a.removeEventListener?.("webglcontextlost",g))}}}var sf={linear:e=>e,smooth:e=>e*e*(3-2*e),in:e=>e*e,out:e=>e*(2-e),inOut:e=>e<.5?2*e*e:1-2*(1-e)**2},km=Object.freeze(Object.keys(sf)),of=e=>Math.max(0,Math.min(1,e));function Fc({duration:e=1,stages:t,cues:r=[]}={}){if(!Number.isFinite(e)||e<=0||!Array.isArray(t)||!t.length)throw new TypeError("A transition requires a positive duration in seconds and at least one stage");let a=0,i=t.map(s=>{let{span:o=1,shader:l="mix",from:f="from",to:c="to",start:d=0,end:u=1,easing:m="linear",mask:g="mask",uniforms:p={},samplers:v={}}=s;if(!Number.isFinite(o)||o<=0||![d,u].every(b=>Number.isFinite(b)&&b>=0&&b<=1)||typeof m!="function"&&!Object.hasOwn(sf,m)||![l,f,c,g].every(b=>typeof b=="string"&&b.length))throw new TypeError("A transition stage requires a positive span, source names, an easing, and endpoints in [0, 1]");let x=a;return a+=o,{begin:x,finish:a,span:o,shader:l,from:f,to:c,start:d,end:u,easing:m,mask:g,uniforms:p,samplers:v}});if(!Number.isFinite(a))throw new RangeError("Transition stage spans exceed the supported range");let n=r.map(s=>{let{at:o,name:l,detail:f}=s;if(!Number.isFinite(o)||o<0||o>1||typeof l!="string"||!l)throw new TypeError("A transition cue requires a name and a normalized time in [0, 1]");return Object.freeze({name:l,detail:f,at:o,time:o*e})}).sort((s,o)=>s.at-o.at);return Object.freeze(n),Object.freeze({duration:e,cues:n,sample(s){if(!Number.isFinite(s))throw new TypeError("Transition time must be finite");let o=of(s/e),l=o*a,f=i.find(m=>l<m.finish)??i.at(-1),c=o===1?1:of((l-f.begin)/f.span),u=(typeof f.easing=="function"?f.easing:sf[f.easing])(c);if(!Number.isFinite(u))throw new TypeError("Transition easing must return a finite number");return{shader:f.shader,from:f.from,to:f.to,mask:f.mask,samplers:f.samplers,progress:o,phase:c,time:o*e,value:f.start+(f.end-f.start)*of(u),uniforms:typeof f.uniforms=="function"?f.uniforms({progress:o,phase:c,time:o*e}):f.uniforms}}})}function Tm(e,{onCue:t}={}){let r=-1/0;return{update(a){let i=e.sample(a);if(i.time>=r)for(let n of e.cues)n.time>r&&n.time<=i.time&&t?.(n);return r=i.time,i},seek(a){let i=e.sample(a);return r=i.time,i},reset(){r=-1/0}}}var Jx=[0,0,0,1],cf=[1,1,1,1],Ba=(e,t,r="from",a="to",i={})=>({shader:e,span:t,from:r,to:a,...i}),Qe=(e,t)=>Ba("mix",t,e,e,{start:0,end:0}),Hr=(e,t,r)=>Ba(e,t,"from","cover",r),Zt=(e,t,r)=>Ba(e,t,"cover","to",r),tn=(e,t,r)=>Ba(e,t,"cover","from",{start:1,end:0,...r}),Gr=e=>[Ba(e,1)],lf=(e,{target:t})=>[tn(e,.43),Qe("cover",.14),Zt(e,.43,{anchor:t})],Em=e=>[Hr(e,.42),Qe("cover",.14),Zt("mix",.44)],it=(e,t,r,a,i={},n)=>({id:e,name:t,duration:r,passes:a,options:i,cues:n}),Zx={"Blackouts and fades":[it("hard-blackout","Hard blackout",.48,[Qe("cover",.82),Qe("to",.18)]),it("fade-out-cut-in","Fade out, cut in",.75,[Hr("mix",.78),Qe("cover",.13),Qe("to",.09)]),it("cut-out-fade-in","Cut out, fade in",.83,[Qe("cover",.26),Zt("mix",.74)]),it("stepped-fade","Stepped fade",.95,[Hr("stepped",.45),Qe("cover",.1),Zt("stepped",.45)],{steps:5}),it("fade-through-white","Fade through white",.84,Em("mix"),{color:cf}),it("fade-through-color","Fade through a shared color",1.05,Em("mix"),{color:[.09,.16,.33,1]}),it("silhouette-to-black","Silhouette to black",1.05,[Hr("silhouette",.81,{mask:"subject"}),Qe("cover",.11),Qe("to",.08)]),it("last-light-out","Last light out",1.18,[Hr("light",.83,{mask:"light"}),Qe("cover",.1),Qe("to",.07)],{width:.16,anchor:[.69,.35]})],"Waking, sleeping, and coming to":[it("first-slit-of-light","First slit of light",1.48,[Qe("cover",.18),Zt("slit",.2,{end:.09,easing:"out"}),Zt("slit",.62,{start:.09,easing:"in"})]),it("eyelid-reveal","Eyelid reveal",1.13,[Qe("cover",.15),Zt("eyelid",.85,{easing:"inOut"})],{strength:.68}),it("sleepy-double-blink","Sleepy double blink",1.68,[Qe("cover",.1),Zt("eyelid",.16,{end:.43}),Zt("eyelid",.09,{start:.43,end:0}),Qe("cover",.11),Zt("eyelid",.54,{easing:"inOut"})],{strength:.64}),it("squint-into-daylight","Squint into daylight",1.65,[Qe("cover",.1),Zt("squint",.19,{end:.36,width:1}),Zt("squint",.14,{start:.36,end:.13,width:1}),Zt("squint",.57,{start:.13,width:({phase:e})=>1-e,easing:"inOut"})],{strength:.55}),it("come-to-in-fragments","Come to in fragments",1.66,[Qe("cover",.14),Qe("fragment1",.09),Qe("cover",.2),Qe("fragment2",.11),Qe("cover",.16),Zt("mix",.16),Qe("to",.14)]),it("drift-off","Drift off",1.83,[tn("upperLid",.27,{end:.52,easing:"in"}),tn("upperLid",.12,{start:.52,end:.79}),tn("upperLid",.2,{start:.79,end:.22}),tn("upperLid",.12,{start:.22,end:.4}),tn("upperLid",.17,{start:.4,easing:"in"}),Qe("cover",.12)],{strength:.75}),it("faint","Faint",.99,[tn("faint",.73,{easing:"in"}),Qe("cover",.27)],{direction:[-.35,1],strength:.28}),it("wake-from-a-dream","Wake from a dream",1.43,[tn("eyelid",.25,{easing:"in"}),Qe("cover",.23),Zt("eyelid",.52,{easing:"out"})],{strength:.65}),it("wake-in-darkness","Wake in darkness",2.08,[Qe("cover",.59),Zt("mix",.41,{easing:"in"})],{},({cue:e="rain",cueAt:t=0,cueDetail:r})=>[{at:t,name:e,detail:r}])],"Irises, wipes, and room changes":[it("character-centered-iris","Character-centered iris",.88,[tn("circle",.74,{easing:"in"}),Qe("cover",.16),Qe("to",.1)]),it("destination-iris","Destination iris",.88,({target:e})=>[Qe("cover",.22),Zt("circle",.78,{anchor:e,easing:"out"})]),it("diamond-iris","Diamond iris",.88,e=>lf("diamond",e)),it("horizontal-squeeze","Horizontal squeeze",.66,e=>lf("slit",e)),it("vertical-split","Vertical split",.69,e=>lf("split",e)),it("side-wipe","Side wipe",.59,Gr("wipe")),it("diagonal-wipe","Diagonal wipe",.65,Gr("wipe"),{direction:[1,.75]}),it("stair-step-wipe","Stair-step wipe",.71,Gr("stairs"),{direction:[1,.85],bands:9}),it("clock-wipe","Clock wipe",.76,Gr("clock"),{width:0}),it("blind-wipe","Blind wipe",.74,Gr("blinds"),{bands:12}),it("doorframe-wipe","Doorframe wipe",.81,[Ba("door",1,"from","to",{mask:"jamb"})],{width:.13,color:[.13,.08,.11,1]}),it("stairwell-blackout","Stairwell blackout",.94,[Hr("wipe",.49),Qe("cover",.16),Zt("wipe",.35,{direction:[0,1]})],{direction:[0,-1]})],"Tiles, dissolves, and encounter transitions":[it("checkerboard-swap","Checkerboard swap",.68,Gr("checker"),{cellSize:13}),it("random-block-blackout","Random block blackout",.6,[Hr("random",.75),Qe("cover",.13),Qe("to",.12)],{cellSize:11,steps:6}),it("tile-flood","Tile flood",.72,[Hr("flood",.73),Qe("cover",.13),Qe("to",.14)],{cellSize:10}),it("spiral-blackout","Spiral blackout",.82,[Hr("spiral",.77),Qe("cover",.12),Qe("to",.11)],{cellSize:14}),it("scanline-build","Scanline build",.58,Gr("scan")),it("pixelate-and-rebuild","Pixelate and rebuild",.87,Gr("pixel"),{cellSize:35}),it("dither-dissolve","Dither dissolve",.72,Gr("dither"),{cellSize:1}),it("color-by-color-dissolve","Color-by-color dissolve",.81,Gr("colors"),{steps:5}),it("strip-pull-apart","Strip pull-apart",.51,Gr("strips"),{bands:10}),it("column-melt","Column melt",1.3,[Ba("columnMelt",1,"from","to",{mask:"melt"})],{cellSize:3}),it("rush-to-black","Rush to black",.56,[Hr("rush",.69,{easing:"in"}),Qe("cover",.17),Qe("to",.14)],{bands:45,strength:.82}),it("freeze-flash-swap","Freeze, flash, swap",.52,[Qe("from",.49),Qe("cover",.14),Qe("to",.37)],{color:cf},()=>[{at:0,name:"freeze"},{at:.49,name:"flash"},{at:.63,name:"swap"}]),it("threat-centered-blackout","Threat-centered blackout",.76,[Hr("threat",.75,{mask:"threat"}),Qe("cover",.12),Qe("to",.13)],{anchor:[.73,.54],width:.21})],"Dreams, memories, and jumps in time":[it("bright-memory-wash","Bright memory wash",1.2,[Hr("exposure",.43),Qe("cover",.16),Zt("mix",.41,{easing:"in"})],{color:cf}),it("palette-drift","Palette drift",1.08,[Ba("palette",.73),Qe("to",.27)],{steps:6,strength:.98,color:[.63,.19,.72,1]}),it("same-room-time-jump","Same-room time jump",1.22,Gr("mix")),it("alternating-era-bands","Alternating-era bands",.91,Gr("era"),{bands:16}),it("lingering-afterimage","Lingering afterimage",1.04,[Qe("from",.12),Ba("afterimage",.88,"from","to",{mask:"subject",easing:"out"})],{strength:.76,width:.3}),it("ripple-into-a-vision","Ripple into a vision",.92,Gr("ripple"),{direction:[1,.32],strength:.073,bands:57,softness:.035}),it("ink-soak","Ink soak",1.22,[Hr("ink",.43),Qe("cover",.15),Ba("ink",.42,"to","cover",{start:1,end:0})],{cellSize:2}),it("black-between-fragments","Black between fragments",1.87,[Qe("from",.13),Qe("cover",.14),Qe("fragment1",.13),Qe("cover",.1),Qe("fragment2",.13),Qe("cover",.1),Qe("to",.27)])]},Am={color:Jx,anchor:[.5,.5],direction:[1,0],cellSize:8,bands:12,steps:6,strength:.65,seed:27,softness:0,width:.19},Qx={color:"u_color",anchor:"u_anchor",direction:"u_direction",cellSize:"u_cells",bands:"u_bands",steps:"u_steps",strength:"u_strength",seed:"u_seed",softness:"u_softness",width:"u_width"},uf={color:4,anchor:2,direction:2},ey={color:[0,1],anchor:[0,1],direction:[-1,1],cellSize:[1,512],bands:[1,512],steps:[1,256],strength:[0,1],seed:[0,16777215],softness:[0,.5],width:[0,1]};function ff(e,t){let[r,a]=ey[e],i=uf[e]?t:[t];if(!Array.isArray(i)&&!ArrayBuffer.isView(i)||i.length!==(uf[e]??1)||!Array.from(i).every(n=>Number.isFinite(n)&&n>=r&&n<=a))throw new RangeError("Invalid transition "+e+" (expected values in ["+r+", "+a+"])");return e==="anchor"?[i[0],1-i[1]]:e==="direction"?[i[0],-i[1]]:uf[e]?Array.from(i):t}var Rm=new Map,Sm=Object.freeze(Object.entries(Zx).flatMap(([e,t])=>t.map(r=>{Rm.set(r.id,r);let a={...r.options};for(let n of Object.keys(a))Array.isArray(a[n])&&(a[n]=Object.freeze([...a[n]]));let i=typeof r.passes=="function"?r.passes({target:Am.anchor}):r.passes;return Object.freeze({id:r.id,name:r.name,group:e,duration:r.duration,defaults:Object.freeze(a),spans:Object.freeze(i.map(n=>n.span))})})));function Fm(e,t={}){let r=Rm.get(e);if(!r)throw new RangeError("Unknown Ink Studio transition "+e);let a={...Am,...r.options,...t};a.target??(a.target=a.anchor),ff("anchor",a.target);let i=typeof r.passes=="function"?r.passes(a):r.passes;if(t.timing!==void 0&&(!Array.isArray(t.timing)||t.timing.length!==i.length||!Array.from(t.timing).every(l=>Number.isFinite(l)&&l>0)))throw new RangeError("Transition timing must contain one positive span for each stage");let n=i.map((l,f)=>{let c=Object.entries(Qx).map(([d,u])=>{let m=l[d]??a[d];return[d,u,typeof m=="function"?m:ff(d,m)]});return{...l,span:t.timing?.[f]??l.span,easing:t.easing??l.easing,uniforms(d){return{...Object.fromEntries(c.map(([u,m,g])=>[m,typeof g=="function"?ff(u,g(d)):g])),...typeof t.uniforms=="function"?t.uniforms(d):t.uniforms}}}}),s=t.cues??r.cues?.(t)??[],o=t.timing&&!t.cues&&e==="freeze-flash-swap"?s.map((l,f)=>({...l,at:n.slice(0,f).reduce((c,d)=>c+d.span,0)/n.reduce((c,d)=>c+d.span,0)})):s;return Fc({duration:t.duration??r.duration,stages:n,cues:o})}var Mm=e=>Math.max(0,Math.min(1,e));function Pm(e,t){if(!Number.isInteger(e)||!Number.isInteger(t)||e<1||t<1||e>8192||t>8192||e*t>16777216)throw new RangeError("Expected positive column melt image dimensions within 8192 \xD7 8192 and 16 megapixels")}function zc(e){let{width:t,height:r,data:a}=e;if(Pm(t,r),!(a instanceof Uint8Array||a instanceof Uint8ClampedArray)||a.length!==t*r*4)throw new TypeError("Expected a column melt image with width, height, and RGBA bytes")}function Cm(e,{strips:t=e.width,spread:r=.55}={}){if(zc(e),!Number.isInteger(t)||t<1||t>e.width||!Number.isFinite(r)||r<0||r>1)throw new RangeError("Expected a strip count within the paint width and spread within [0, 1]");let a=new Uint8Array(t*4);for(let o=0;o<e.width;o++){let f=Math.floor((o+.5)*t/e.width)*4;for(let c=0;c<e.height;c++){let d=(c*e.width+o)*4,u=e.data[d+3]/255;for(let m=0;m<3;m++)a[f+m]=Math.max(a[f+m],Math.round(e.data[d+m]*u))}}let i=new Float64Array(t);for(let o=0;o<t;o++)i[o]=a[o*4]?1-a[o*4]/255:1/0;i.every(o=>o===1/0)&&(i[Math.floor((t-1)/2)]=0);let n=r/Math.max(1,t-1),s=(o,l)=>n*(1+4*Math.max(a[o*4+1],a[l*4+1])/255);for(let o=1;o<t;o++)i[o]=Math.min(i[o],i[o-1]+s(o,o-1));for(let o=t-2;o>=0;o--)i[o]=Math.min(i[o],i[o+1]+s(o,o+1));for(let o=0;o<t;o++)a[o*4]=Math.round(Mm(i[o])*255),a[o*4+3]=255;return{width:t,height:1,data:a}}function zm(e,t,r){let a=Math.imul(e+r,1664525)+Math.imul(t+r*11,1013904223)^2246822519;return a=Math.imul(a^a>>>16,2246822519),a=Math.imul(a^a>>>13,3266489917),(a>>>8)/16777216}function ty(e,t,r,a){let i=.6*t,n=Mm((e-i)/(1-i)),s=.14*r,o=.52*r,l=.1*r;if(n<s)return Math.round(a*l*n/s);let f=Math.max(0,(n-s-o)/(1-s-o));return Math.round(a*(l+(1-l)*f*f))}function Dm(e,t,{progress:r=0,map:a,cellSize:i=3,seed:n=27,width:s=e.width,height:o=e.height}={}){if(zc(e),zc(t),Pm(s,o),!Number.isFinite(r)||!Number.isFinite(i)||i<1||i>512||!Number.isFinite(n)||n<0||n>16777215)throw new RangeError("Expected finite progress, cellSize within [1, 512], and seed within [0, 16777215]");if(a!==void 0&&(zc(a),a.height!==1))throw new RangeError("Expected a one-row column melt map");let l=new Uint8Array(s*o*4),f=Math.round(i),c=Math.floor(n);for(let d=0;d<s;d++){let u=Math.floor(a?(d+.5)*a.width/s:d/f),m=a?a.data[u*4]/255:zm(u,3,c),g=a?a.data[u*4+2]/255:zm(u,19,c)>.82?.62:0,p=r<=0?0:r>=1?o:ty(r,m,g,o),v=Math.floor((d+.5)*e.width/s),x=Math.floor((d+.5)*t.width/s);for(let b=0;b<o;b++){let y=b<p,_=y?t:e,A=y?x:v,w=y?b:b-p,T=(Math.floor((w+.5)*_.height/o)*_.width+A)*4,R=(b*s+d)*4;l[R]=_.data[T],l[R+1]=_.data[T+1],l[R+2]=_.data[T+2],l[R+3]=_.data[T+3]}}return{width:s,height:o,data:l}}function Im(e,{brush:t,project:r,commit:a,preview:i}={}){if(typeof t!="function"||typeof r!="function"||typeof a!="function")throw new TypeError("Drawing input needs brush, project and commit callbacks");let n,s=p=>p.kind==="fill"?3:1;function o({mark:p,points:v,pressure:x}){let b=v.map(y=>y.slice());return p.kind==="fill"?{...p,rings:[b]}:{...p,points:b,pressure:x.slice()}}function l(p,v=!1){let{points:x,pressure:b,mark:y}=n,_=r(p,y);if(_==null)return;let A=y.surface||y.kind==="fill"?2:3;if(!Array.isArray(_)||_.length!==A||!_.every(Number.isFinite))throw new TypeError("Drawing projection must return a finite "+A+"D point or null");let w=p.pointerType==="pen"?v?b.at(-1):Math.min(1,Math.max(0,p.pressure)):1;if(x.at(-1)?.every((k,T)=>k===_[T])){!v&&y.kind==="stroke"&&(b[b.length-1]=Math.max(w,b.at(-1)));return}x.push(_.slice()),b.push(w)}function f(p){if(n||p.button!==0)return;let v=t(p);if(v!=null){if(v.kind!=="stroke"&&v.kind!=="fill")throw new TypeError("Drawing brush needs kind stroke or fill");n={id:p.pointerId,mark:{...v},points:[],pressure:[]};try{if(l(p),!n.points.length){n=void 0;return}e.setPointerCapture(p.pointerId)}catch(x){throw n=void 0,x}p.preventDefault(),i?.(o(n))}}function c(p){if(n?.id===p.pointerId){for(let v of p.getCoalescedEvents?.()||[])l(v);l(p),p.preventDefault(),i?.(o(n))}}function d(p,v){if(!n||p&&p.pointerId!==n.id)return;let x=n;try{v&&l(p,!0)}finally{n=void 0,e.hasPointerCapture(x.id)&&e.releasePointerCapture(x.id),i?.(null)}v&&x.points.length>=s(x.mark)&&a(o(x))}let u=p=>d(p,!0),m=p=>d(p,!1),g={pointerdown:f,pointermove:c,pointerup:u,pointercancel:m,lostpointercapture:m};for(let[p,v]of Object.entries(g))e.addEventListener(p,v);return{cancel:()=>d(void 0,!1),dispose(){for(let[p,v]of Object.entries(g))e.removeEventListener(p,v);d(void 0,!1)}}}var ry=e=>typeof e=="string"&&/^[A-Za-z0-9_][A-Za-z0-9._/-]{0,127}$/.test(e),Bm=e=>Number.isFinite(e)&&e>=0&&e<=1;function Lm(e){if(e!==void 0&&(!e||!Array.isArray(e.assets)||e.assets.length<1||e.assets.length>8||!Array.from(e.assets).every(ry)||new Set(e.assets).size!==e.assets.length||!Bm(e.smoothing)||!Array.isArray(e.sends)||e.sends.length>e.assets.length||!Array.from(e.sends).every(t=>t&&e.assets.includes(t.asset)&&Bm(t.gain))||new Set(e.sends.map(t=>t.asset)).size!==e.sends.length))throw new TypeError("Invalid spatial audio room response frame")}function Om(e,t,r){let a=new Map,i;function n(f,c,d,u){let m=f.send.gain,g=f.automation;if(g?.target===c&&g.smoothing===d)return;let p=g?.smoothing?g.target+(g.level-g.target)*Math.exp((g.at-u)/g.smoothing):g?.target;m.cancelScheduledValues(u),g&&d?(m.setValueAtTime(p,u),m.setTargetAtTime(c,u,d)):m.setValueAtTime(c,u),f.automation={target:c,smoothing:d,at:u,level:p??c}}function s(f){let c=e.createGain(),d=e.createConvolver(),u={send:c,convolver:d};return d.channelCount=2,d.channelCountMode="explicit",d.normalize=!1,c.connect(d),d.connect(t),i.connect(c),a.set(f,u),u.pending=r(f).then(m=>{if(a.get(f)===u){if(![1,2].includes(m.numberOfChannels)||m.sampleRate!==e.sampleRate||m.length>Math.min(e.sampleRate*8,262144))throw new RangeError("Room response needs a bounded mono or stereo AudioBuffer at the context sample rate: "+f);d.buffer=m}}).catch(m=>{if(a.get(f)===u)throw o(f,u),m}),u}function o(f,{send:c,convolver:d}){a.delete(f),i.disconnect(c),c.disconnect(),d.disconnect()}function l(f){let c=f?.assets??[],d=e.currentTime;if(!i&&c.length){if(typeof e.createConvolver!="function")throw new TypeError("Room response requires a Web Audio ConvolverNode");i=e.createGain(),i.channelCount=2,i.channelCountMode="explicit"}if(new Set([...a.keys(),...c]).size>8)throw new RangeError("Reset spatial audio before loading more than eight room response assets");let u=[];for(let m of c)u.push((a.get(m)??s(m)).pending);for(let[m,g]of a)n(g,f?.sends.find(p=>p.asset===m)?.gain??0,f?.smoothing??.035,d);return u.length?Promise.all(u):void 0}return{get input(){return i},update:l,reset(){for(let[f,c]of a)o(f,c)}}}var Gm=yr(Nm(),1),ay={},ei=Gm.default??globalThis[Symbol.for("ink-studio.binaural-profile")],Mc=new WeakMap;async function Um(e,{sha256:t}={}){if(!(e instanceof ArrayBuffer)&&!ArrayBuffer.isView(e))throw new TypeError("Expected binaural profile bytes");if(!ei.hash(t))throw new TypeError("Expected a lowercase SHA-256 for the binaural profile");if(!e.byteLength||e.byteLength>ei.maxBytes)throw new RangeError("Binaural profile exceeds its byte budget");let r=e instanceof ArrayBuffer?new Uint8Array(e).slice():new Uint8Array(e.buffer,e.byteOffset,e.byteLength).slice(),a=await globalThis.crypto.subtle.digest("SHA-256",r);if(Array.from(new Uint8Array(a),i=>i.toString(16).padStart(2,"0")).join("")!==t)throw new Error("Binaural profile SHA-256 mismatch");return ei.decode(r,t)}function qm(e,t){let r=ei.compile(t),a=ei.prepare(r,e.sampleRate);if(!e.audioWorklet||typeof AudioWorkletNode!="function")throw new Error("Pinned binaural preview needs AudioWorklet support in a secure context");function i(){if(!Mc.has(e)){let n=e.audioWorklet.addModule(new URL("./spatial-binaural-worklet.mjs",ay.url)).catch(s=>{throw Mc.delete(e),s});Mc.set(e,n)}return Mc.get(e)}return{get ready(){return i()},open(n,s,o){let l=ei.direction(n,s),f=o,c=new AudioWorkletNode(e,"ink-binaural-profile",{numberOfInputs:1,numberOfOutputs:1,channelCount:1,channelCountMode:"explicit",outputChannelCount:[2],processorOptions:{kernel:a.kernel(l),transition:a.transition,cutoff:o}});return{node:c,update(d,u,m){let g=ei.direction(d,u),p=g.some((v,x)=>Math.abs(v-l[x])>1e-8);!p&&f===m||(p&&(l=g),f=m,c.port.postMessage({at:Math.round(e.currentTime*e.sampleRate),cutoff:m,...p&&{kernel:a.kernel(l)}}))}}}}}var $m=yr(Vm(),1),iy={},La=$m.default??globalThis[Symbol.for("ink-studio.crowd-audio")],Pc=new WeakMap;function ny(e){if(!Pc.has(e)){if(!e.audioWorklet||typeof AudioWorkletNode!="function")throw new Error("Audio aggregation needs AudioWorklet in a secure context");let t=e.audioWorklet.addModule(new URL("./crowd-audio-worklet.mjs",iy.url)).catch(r=>{throw Pc.delete(e),r});Pc.set(e,t)}return Pc.get(e)}function Km(e,{panning:t,asset:r,output:a,room:i,captionOffers:n,onGrains:s}){let o,l=new WeakMap;function f(g){if(!l.has(g)){let p=Array.from({length:g.numberOfChannels},(v,x)=>g.getChannelData(x));l.set(g,{sampleRate:g.sampleRate,duration:g.duration,sample(v){if(p.length===1)return p[0][v]??0;let x=0;for(let b of p)x+=b[v]??0;return x/p.length}})}return l.get(g)}function c(){if(o){for(let{input:g,spatial:p,pinned:v}of o.nodes.values())g.port.postMessage({clear:!0}),g.port.close(),g.disconnect(),p.disconnect(),v?.node.port.close();o=void 0}}function d(g,p,v){let x=La.point(g.listener.position,La.direction(p,g.seats));v.pinned?v.pinned.update(g.listener,x,22e3):v.spatial.positionX?x.forEach((b,y)=>v.spatial["position"+"XYZ"[y]].setValueAtTime(b,e.currentTime)):v.spatial.setPosition(...x),i.input&&v.room!==i.input&&(v.room&&v.spatial.disconnect(v.room),v.spatial.connect(i.input),v.room=i.input)}function u(g,p,v){let x=new AudioWorkletNode(e,"ink-crowd-audio",{numberOfInputs:0,numberOfOutputs:1,outputChannelCount:[1],processorOptions:{packets:v}}),b=La.point(g.listener.position,La.direction(p,g.seats)),y=g.binaural?.open(g.listener,b,22e3),_=y?.node??new PannerNode(e,{panningModel:t,rolloffFactor:0,positionX:b[0],positionY:b[1],positionZ:b[2]});s&&(x.port.onmessage=({data:w})=>{if(o!==g||!w.marks?.length)return;let k=La.point(g.listener.position,La.direction(p,g.seats));s(w.marks.map(T=>({...T,at:k})),g.listener)});let A={input:x,spatial:_,pinned:y};return d(g,p,A),x.connect(_),_.connect(a(g.config.bus)),g.nodes.set(p,A),A}function m({seats:g,config:p,listener:v,binaural:x,voices:b,time:y,ready:_}){if(!g||!v){c();return}let A=JSON.stringify([g,p]);if(o&&(o.key!==A||o.binaural!==x)&&c(),!o&&!b.length)return;let w=o??(o={key:A,seats:g,config:p,listener:v,binaural:x,nodes:new Map,until:new Map});w.listener=v;for(let[z,M]of w.nodes)d(w,z,M);if(!b.length)return;let k=ny(e),T=e.sampleRate,R=e.currentTime,h=new Map,E=T/4;for(let z of b){let M=La.sector(z.apparentSource??z.position,v.position,g),S=z.onset===void 0?0:Math.max(0,y-z.onset),I=Math.round(T*(R+Math.max(.001,La.monitorDelay+z.delay+(z.startDelay??0)-S))),D=M+":"+Math.floor(I/E);h.has(D)||h.set(D,{index:M,members:[]}),h.get(D).members.push({voice:z,start:I}),w.until.set(M,Math.max(w.until.get(M)??0,I/T+p.grain))}let F=0,B=Array.from(h.values(),async({index:z,members:M})=>{let S=await Promise.all(M.map(j=>r(j.voice))),I=Math.min(...M.map(j=>j.start)),D=0;M.forEach((j,U)=>{if(j.source=f(S[U]),j.length=La.grainFrames(j.voice,j.source,T,p.grain),D=Math.max(D,j.start-I+j.length),F+=j.length*S[U].numberOfChannels,F>32e6)throw new RangeError("Preview voice aggregation exceeds its grain processing budget")});let L=new Float32Array(D);for(let{source:j,length:U,voice:O,start:q}of M)La.addGrain(L,q-I,U,j,{...O,gain:O.gain*p.gain},T);let P=n&&M.flatMap(({voice:j,start:U,length:O})=>{let{cue:q,selection:W,sourceEvent:Y}=j,K=W?.family;return O&&n({cue:q,family:K})?[{cue:q,family:K,eventId:Y,offset:U-I,length:O}]:[]});return{index:z,origin:I,samples:L,marks:P}});return Promise.all([k,_,...B]).then(([,,...z])=>{if(o!==w)return;let M=new Map;for(let{index:S,origin:I,samples:D,marks:L}of z)D.length&&(M.has(S)||M.set(S,[]),M.get(S).push({at:I,samples:D,...L?.length&&{marks:L}}));for(let[S,I]of M){let D=w.nodes.get(S);if(!D)u(w,S,I);else for(let L of I)D.input.port.postMessage(L,[L.samples.buffer])}}).catch(z=>{if(o===w)throw c(),z})}return{update:m,reset:c,active:()=>o&&[...o.until.values()].some(g=>g>e.currentTime)}}var nv=yr(Hm(),1),iv=yr(Jm(),1),ov=yr(Qm(),1),sv=yr(tv(),1),ti=nv.default??globalThis[Symbol.for("ink-studio.world-voice-budget")],rv=iv.default??globalThis[Symbol.for("ink-studio.spatial-radiation")],Cc=ov.default??globalThis[Symbol.for("ink-studio.contact-pulse")],oy=sv.default??globalThis[Symbol.for("ink-studio.directional-captions")],sy=(e,t,r)=>Math.min(r,Math.max(t,e)),kt=(e,t,r)=>Number.isFinite(e)&&e>=t&&e<=r,cy=["dialogue","foley","effects","ambience","music"],cv=["low","mid","high"],av=e=>cv.every(t=>kt(e?.[t],0,16384)),Ko=e=>Array.isArray(e)&&e.length===3&&e.every(Number.isFinite);function lv(e,{resolveAsset:t,destination:r=e?.destination,destinations:a={},panning:i="HRTF",maxVoices:n,smoothing:s=.025,captions:o}={}){if(typeof e?.createBufferSource!="function"||!e.listener||!r||typeof t!="function"||!["HRTF","equalpower"].includes(i)||n!==void 0&&(!Number.isSafeInteger(n)||n<1||n>128)||!kt(s,0,1))throw new TypeError("Spatial audio needs a Web Audio context, asset resolver, and valid mix settings");if(!a||![Object.prototype,null].includes(Object.getPrototypeOf(a))||Object.entries(a).some(([$,ne])=>!cy.includes($)||ne?.context!==e||typeof ne.connect!="function"))throw new TypeError("Spatial audio bus destinations must be AudioNodes on the player context");let l=new Map(Object.entries(a)),f=$=>l.get($.bus)??r,c=new Map,d=new Set,u=new Map,m=new Set,g=new Set,p=o===void 0?null:oy.live(o,e.sampleRate),v=Om(e,l.get("effects")??r,M),x=Km(e,{panning:i,asset:S,output:$=>l.get($)??r,room:v,captionOffers:p?.offers,onGrains:p&&(($,ne)=>$.forEach(G=>p.confirm(G,ne)))}),b=new WeakMap,y=new Map,_=ti.compile({maxVoices:n??32,reservedVoices:0}),A=!1,w=-1/0,k=_,T=!1,R,h,E,F,B=Object.freeze({selected:[],rejected:[]});function z($){d.add($),d.size>8192&&d.delete(d.values().next().value)}function M($){if(!u.has($)){let ne=Promise.resolve().then(()=>t($)).then(G=>{if(!G||!kt(G.duration,Number.EPSILON,1e9)||typeof G.getChannelData!="function")throw new TypeError("Audio asset resolver must return an AudioBuffer for "+$);return G}).catch(G=>{throw u.get($)===ne&&u.delete($),G});u.set($,ne),u.size>512&&u.delete(u.keys().next().value)}return u.get($)}function S($){return $.stickSlip?Promise.resolve().then(()=>{let ne=Cc.key($.stickSlip);if(!y.has(ne)){let{samples:G,sampleRate:J}=Cc.render($.stickSlip,e.sampleRate),X=e.createBuffer(1,G.length,J);X.getChannelData(0).set(G),y.set(ne,X),y.size>128&&y.delete(y.keys().next().value)}return y.get(ne)}):M($.asset)}function I($,ne,G,J=!1){$.cancelScheduledValues(G),s&&!J?$.setTargetAtTime(ne,G,s):$.setValueAtTime(ne,G)}function D($,ne,G,J,X){G.forEach((re,V)=>I($[ne+"XYZ"[V]],re,J,X))}function L($,ne){if(!$)return;let G=e.listener,J=e.currentTime;G.positionX?(D(G,"position",$.position,J,ne),D(G,"forward",$.forward,J,ne),D(G,"up",$.up,J,ne)):(G.setPosition(...$.position),G.setOrientation(...$.forward,...$.up))}function P($,ne){if(!$.source)return;let{voice:G,gain:J,low:X,high:re,filter:V,panner:Z,radiationTrim:H}=$,Q=e.currentTime;if(G.contact){let ge=Math.max(Q,$.started),{remaining:xe,targetGain:ye}=G.contact;$.source.playbackRate.setValueAtTime(G.rate,ge),J.gain.cancelScheduledValues(ge),J.gain.setValueAtTime(G.gain,ge),xe&&J.gain.linearRampToValueAtTime(ye,ge+xe)}else I(J.gain,G.gain,Q,ne),G.propagation?.arrival!==void 0&&$.source.playbackRate.setValueAtTime(G.rate,Math.max(Q,$.started));let Se=ge=>G.gain>0?sy(20*Math.log10(Math.max(1e-8,G.bands[ge]/G.gain)),-60,40):0;if(H){let ge=rv.shelf(G.bands,G.gain);I(X.gain,ge.low,Q,ne),I(re.gain,ge.high,Q,ne),I(H.gain,ge.mid,Q,ne)}else V&&(I(X.gain,Se("low"),Q,ne),I(re.gain,Se("high"),Q,ne));if(V&&I(V.frequency,H&&G.cutoff===22e3?e.sampleRate/2:Math.min(G.cutoff,e.sampleRate*.49),Q,ne),$.tone){let{highpass:ge,lowpass:xe,peaks:ye}=$.tone,Te=G.processing,Fe=e.sampleRate/2;I(ge.frequency,Math.min(Te.highpass,Fe*.98),Q,ne),I(xe.frequency,Te.lowpass===22e3?Fe:Math.min(Te.lowpass,Fe*.98),Q,ne),ye.forEach((Re,Oe)=>{let je=Te.peaks[Oe];I(Re.gain,je?.gainDb??0,Q,ne),je&&(I(Re.frequency,Math.min(je.hz,Fe*.98),Q,ne),I(Re.Q,je.q,Q,ne))})}if(Z){let ge=G.apparentSource??G.position;Z.positionX?D(Z,"position",ge,Q,ne):Z.setPosition(...ge)}}function j($){if(!$.disconnected){$.disconnected=!0,g.delete($),$.binaural?.node.port.close();for(let ne of $.nodes)ne.disconnect()}}function U($){for(let ne of $.branches??[])j(ne)}function O($,ne=!1){if(c.get($.voice.id)===$&&c.delete($.voice.id),p?.advance(p.stamp(e.currentTime),R),p?.cancel($),!$.source)return;let G=e.currentTime,J=ne&&e.state==="running"&&$.started<=G?T?k.stealFade:s*3:0;if(J){for(;m.size>=k.maxVoices;)O(m.values().next().value);for(let X of $.branches)if(!X.ended){let re=X.gain.gain;T?(re.cancelAndHoldAtTime?re.cancelAndHoldAtTime(G):I(re,re.value,G,!0),re.linearRampToValueAtTime(0,G+J)):I(re,0,G)}m.add($)}else m.delete($);for(let X of $.branches)X.ended||X.source.stop(G+J);J||U($)}function q(){for(let $ of c.values())O($);for(let $ of m)O($);for(let $ of g)j($);x.reset(),v.reset(),R=void 0,d.clear(),p?.reset(),B=Object.freeze({selected:[],rejected:[]}),w=-1/0}function W($){if($.numberOfChannels<=2)return $;if(!b.has($)){let ne=e.createBuffer(1,$.length,$.sampleRate),G=ne.getChannelData(0),J=$.numberOfChannels;for(let X=0;X<J;X++){let re=$.getChannelData(X),V=.5/Math.ceil((J-X%2)/2);for(let Z=0;Z<G.length;Z++)G[Z]+=re[Z]*V}b.set($,ne)}return b.get($)}function Y($,ne,G){let J=Math.max(e.currentTime,G),X=J-G,re=$.offset+X*$.rate,V=$.duration===void 0?void 0:$.duration-X;if($.mode==="loop"&&(re%=ne.duration),re>=ne.duration||V!==void 0&&V<=0)return;let Z=e.createBufferSource(),H=e.createGain(),Q=$.position&&F?.open(R,$.apparentSource??$.position,$.cutoff),Se=$.radiation||!Q,ge=Se?e.createBiquadFilter():null,xe=Se?e.createBiquadFilter():null,ye=Q?null:e.createBiquadFilter(),Te=$.radiation?e.createGain():null;Z.buffer=Q?W(ne):ne,Z.loop=$.mode==="loop",Z.playbackRate.value=$.rate;let Fe=[Z,H],Re=Z,Oe;if(Se){let[Ce,ke]=rv.crossovers(e.sampleRate);ge.type="lowshelf",ge.frequency.value=Ce,xe.type="highshelf",xe.frequency.value=Te?ke:Math.min(2600,e.sampleRate*.4)}ye&&(ye.type="lowpass",ye.Q.value=-3);for(let Ce of[ge,xe,Te,ye])Ce&&(Re.connect(Ce),Fe.push(Ce),Re=Ce);if($.processing){let Ce=e.createBiquadFilter(),ke=e.createBiquadFilter();Ce.type="highpass",ke.type="lowpass",Ce.Q.value=ke.Q.value=-3.01029995664;let _e=Array.from({length:4},()=>{let me=e.createBiquadFilter();return me.type="peaking",me});for(let me of[Ce,..._e,ke])Re.connect(me),Fe.push(me),Re=me;Oe={highpass:Ce,peaks:_e,lowpass:ke}}Re.connect(H);let je,de;Q?de=Q.node:$.position&&(je=e.createPanner(),je.panningModel=i,je.rolloffFactor=0,de=je),de?(H.connect(de),de.connect(f($)),Fe.push(de),v.input&&de.connect(v.input)):H.connect(f($));let Ue={voice:$,source:Z,low:ge,high:xe,filter:ye,gain:H,panner:je,spatialNode:de,binaural:Q,nodes:Fe,tone:Oe,radiationTrim:Te,started:J,offset:re,remaining:V};return Q&&(de.port.onmessage=()=>j(Ue)),Ue}function K($,ne,G,J){let X=($.propagation||$.stickSlip)&&$.onset!==void 0?Math.max(0,J-$.onset):0,re=ne+$.delay+($.startDelay??0)+($.stickSlip?Cc.monitorDelay:0)-X,V={voice:$,when:$.stickSlip?Math.max(ne,re):re,branches:[]};c.set($.id,V);let Z=S($);return V.pending=(G&&$.position?Promise.all([Z,G]).then(([H])=>H):Z).then(H=>{if(A||c.get($.id)!==V)return;let Q=V.voice;V.direct=Y(Q,H,V.when),V.direct&&V.branches.push(V.direct);for(let ge of Q.reflections??[]){let{gain:xe,cutoff:ye,apparentSource:Te,radiation:Fe}=ge,Re=Y({...Q,gain:xe,cutoff:ye,apparentSource:Te,radiation:Fe,bands:Fe?ge.bands:{low:xe,mid:xe,high:xe}},H,V.when+ge.delay);Re&&V.branches.push(Re)}let Se=V.branches.length;if(!Se){c.delete(Q.id),Q.mode==="clip"&&z(Q.id);return}V.source=V.branches[0].source,V.started=V.branches[0].started;for(let ge of V.branches){let{source:xe,started:ye,offset:Te,remaining:Fe}=ge;P(ge,!0),xe.onended=()=>{ge.ended=!0,ge.binaural&&!ge.disconnected?(g.add(ge),ge.spatialNode.port.postMessage({end:!0})):j(ge),!--Se&&(m.delete(V),c.get(Q.id)===V&&(c.delete(Q.id),Q.mode==="clip"&&z(Q.id)))},Fe===void 0?xe.start(ye,Te):xe.start(ye,Te,Fe*Q.rate)}if(p&&Q.mode==="cue"){let ge=V.branches.filter(xe=>xe.voice.gain>0).reduce((xe,ye)=>!xe||ye.started<xe.started?ye:xe,null);if(ge){let{cue:xe,selection:ye,sourceEvent:Te,acousticOpening:Fe,apparentSource:Re,position:Oe}=ge.voice;p.queue(V,{sample:p.stamp(ge.started),cue:xe,family:ye?.family,eventId:Te,opening:Fe,at:Re??Oe})}}}).catch(H=>{if(c.get($.id)===V)throw c.delete($.id),$.mode==="cue"&&d.delete($.id),U(V),H}),V.pending}function ae($){return $&&kt($.highpass,0,4e3)&&kt($.lowpass,40,22e3)&&Array.isArray($.peaks)&&$.peaks.length<=4&&Array.from($.peaks).every(ne=>ne&&kt(ne.hz,40,16e3)&&kt(ne.q,.25,12)&&kt(ne.gainDb,-24,18))}function te($){return $&&typeof $.profile=="string"&&kt($.angle,0,180)&&Ko($.forward)&&cv.every(ne=>kt($.db?.[ne],-72,0))}function pe($){let ne=$.propagation;return ne&&$.position&&["loop","cue"].includes($.mode)&&kt(ne.travelSeconds,0,1e13)&&kt(ne.delaySeconds,0,30)&&kt(ne.rateScale,.25,4)&&kt(ne.cents,-2400,2400)&&(ne.arrival===void 0?$.mode==="cue":$.mode==="loop"&&kt(ne.arrival,0,30))&&($.onset===void 0||kt($.onset,0,1e9))}function oe($){if(!$||!kt($.time,0,1e9)||!Array.isArray($.active)||!Array.isArray($.cues)||$.active.length+$.cues.length>4096||$.listener&&![$.listener.position,$.listener.forward,$.listener.up].every(Ko))throw new TypeError("Expected a spatial audio mix frame");Lm($.roomResponse);let ne=new Set;for(let[G,J]of[[$.active,["loop","clip"]],[$.cues,["cue"]]])for(let X of G){if(typeof X?.id!="string"||ne.has(X.id)||typeof X.asset!="string"||!J.includes(X.mode)||!ti.validVoice(X)||!kt(X.gain,0,16384)||!av(X.bands)||!kt(X.rate,.001,64)||!kt(X.offset,0,65e9)||!kt(X.cutoff,20,22e3)||X.contact&&(X.mode!=="loop"||!kt(X.contact.targetGain,0,16384)||!kt(X.contact.remaining,0,10.000001))||X.startDelay!==void 0&&(X.mode!=="cue"||!kt(X.startDelay,0,10))||X.processing!==void 0&&!ae(X.processing)||X.radiation!==void 0&&(!X.position||!te(X.radiation))||X.propagation!==void 0&&!pe(X)||X.stickSlip!==void 0&&(X.mode!=="cue"||!Cc.valid(X.stickSlip)||!kt(X.onset,0,$.time))||X.reflections!==void 0&&(X.mode!=="cue"||!X.position||!Array.isArray(X.reflections)||X.reflections.length>8||!Array.from(X.reflections).every(re=>re&&kt(re.gain,0,16384)&&kt(re.cutoff,20,22e3)&&kt(re.delay,1e-4,.25)&&Ko(re.apparentSource)&&(re.radiation===void 0||te(re.radiation)&&av(re.bands))))||!kt(X.delay,0,1e9)||X.position!==null&&!Ko(X.position)||X.apparentSource!==void 0&&!Ko(X.apparentSource)||(X.mode==="clip"?!kt(X.duration,0,1e9):X.mode==="cue"&&X.sound?!kt(X.duration,.001,3600):X.duration!==void 0))throw new TypeError("Invalid spatial audio voice");ne.add(X.id)}}return Object.freeze({update($,{seek:ne=!1}={}){if(A)throw new Error("Spatial audio player is disposed");oe($);let G=$.voiceBudget===void 0?null:ti.compile($.voiceBudget);T=G!==null;let J=n===void 0?G?.maxVoices:Math.min(n,G?.maxVoices??n);k=G?{...G,maxVoices:J,reservedVoices:Math.min(G.reservedVoices,J)}:_;let X=$.binauralProfile,re=h!==X&&(h===void 0||X===void 0||JSON.stringify(X)!==(E??(E=JSON.stringify(h)))),V=re?X===void 0?void 0:qm(e,X):F;(ne||$.time<w||re&&w!==-1/0)&&q(),re&&(E=void 0),F=V,h=X,p?.advance(p.stamp(e.currentTime),R),R=$.listener;let Z=!!v.input,H=v.update($.roomResponse);if(!Z&&v.input)for(let _e of[...c.values(),...m])for(let me of _e.branches)me.spatialNode&&!me.ended&&me.spatialNode.connect(v.input);L($.listener,w===-1/0),w=$.time;let Q=new Map;for(let _e of c.values())_e.voice.mode==="cue"&&Q.set(_e.voice.id,_e.voice);for(let _e of $.active){let me=_e.contact&&(_e.contact.targetGain>0||!T&&c.has(_e.id));(_e.gain>0||me)&&!d.has(_e.id)&&Q.set(_e.id,_e)}for(let _e of $.cues)d.has(_e.id)||(z(_e.id),_e.gain>0&&Q.set(_e.id,_e));let Se=[...Q.values()].map(_e=>({..._e,incumbent:c.has(_e.id),gain:T?Math.max(_e.gain,_e.contact?.targetGain??0):_e.gain})),ge=T||Se.some(_e=>_e.priority!==void 0||_e.protected!==void 0),xe=$.jointPriority,ye=ti.prioritize(Se,k,xe&&ti.compilePriority(xe.sound)),Te=ye.policy.aggregation&&R?ti.selectWithTextures(ye.candidates,ye.policy,x.active(),ge):ti.select(ye.candidates,ye.policy,ge),Fe=new Set(xe?.sound.cues),Re=new Map([...Te.selected].map(_e=>[_e,Q.get(_e)])),Oe=(_e,me)=>{let{cue:Ne,priority:st=0,protected:tt=!1,group:Ve}=Q.get(_e),Ke=Fe.has(Ne);return Object.freeze({id:_e,cue:Ne,priority:Ke?100:st,protected:Ke||tt,...Ke&&{promoted:!0},...Ve!==void 0&&{group:Ve},...me})};for(B=Object.freeze({time:$.time,limit:k.maxVoices,reservedVoices:ye.policy.reservedVoices,...xe&&{priorityWindow:xe.id},selected:Object.freeze([...Re.keys()].map(_e=>Oe(_e,{}))),...ye.policy.aggregation&&{aggregation:Object.freeze({slots:Te.seats??0,count:Te.overflow?.size??0})},rejected:Object.freeze([...Te.rejected].map(([_e,me])=>Oe(_e,{reason:me,action:Te.overflow?.has(_e)?"aggregated":c.has(_e)?"displaced":Q.get(_e).mode==="cue"?"dropped":"virtual"})))});m.size>k.maxVoices;)O(m.values().next().value);for(let _e of c.values())Re.has(_e.voice.id)||O(_e,!0);let je=[H,F?.ready].filter(Boolean),de=je.length?Promise.all(je):void 0,Ue=de?[de]:[],Ce=e.currentTime,ke=x.update({seats:Te.seats,config:ye.policy.aggregation,listener:R,binaural:F,time:$.time,ready:de,voices:Te.overflow?[...Te.overflow].map(_e=>Q.get(_e)):[]});ke&&Ue.push(ke);for(let[_e,me]of Re){let Ne=c.get(_e);if(Ne&&(Ne.voice.asset!==me.asset||!me.contact&&me.propagation?.arrival===void 0&&Ne.voice.rate!==me.rate||!!Ne.voice.processing!=!!me.processing||!!Ne.voice.radiation!=!!me.radiation||f(Ne.voice)!==f(me)||!!Ne.voice.position!=!!me.position)&&(O(Ne),Ne=void 0),Ne){Ne.source||(me.mode!=="cue"&&(Ne.when=e.currentTime+me.delay),Ue.push(Ne.pending)),Ne.voice=me,Ne.direct&&!Ne.direct.ended&&(Ne.direct.voice=me,P(Ne.direct,!1));for(let st of Ne.branches)if(st.binaural&&!st.ended){let{position:tt,apparentSource:Ve,cutoff:Ke}=st.voice;st.binaural.update(R,Ve??tt,Ke)}}else Ue.push(K(me,Ce,de,$.time))}return Promise.all(Ue).then(()=>{})},reset:q,inspectVoices:()=>B,...p&&{readCaptions:()=>p.read(p.stamp(e.currentTime),R)},dispose(){A||(A=!0,q(),F=h=E=void 0,u.clear(),y.clear())}})}var E3=yr(gf(),1),pv=yr(dv(),1),ly={},xf=pv.default??globalThis[Symbol.for("ink-studio.room-impulse-capture")],Ic=new WeakMap,Xo=()=>new DOMException("Room capture cancelled","AbortError");async function hv({channels:e=1,deviceId:t,signal:r}={}){if(![1,2].includes(e))throw new RangeError("Room capture takes one or two input channels");if(!globalThis.navigator?.mediaDevices?.getUserMedia)throw new Error("Microphone capture needs a secure browser origin");if(r?.aborted)throw Xo();let a=navigator.mediaDevices.getUserMedia({audio:{channelCount:{ideal:e},echoCancellation:!1,autoGainControl:!1,noiseSuppression:!1,...t&&{deviceId:{exact:t}}}}),i=await(r?new Promise((s,o)=>{let l=()=>o(Xo());r.addEventListener("abort",l,{once:!0}),a.then(f=>{r.removeEventListener("abort",l),r.aborted?f.getTracks().forEach(c=>c.stop()):s(f)},f=>{r.removeEventListener("abort",l),o(f)})}):a),n=i.getAudioTracks()[0]?.getSettings()??{};if(["echoCancellation","autoGainControl","noiseSuppression"].some(s=>n[s]===!0))throw i.getTracks().forEach(s=>s.stop()),new Error("Disable echo cancellation, automatic gain and noise suppression on this input");return i}async function mv(e,t,{sweep:r,channels:a=1,signal:i,destination:n=e?.destination}={}){if(!e?.audioWorklet||typeof AudioWorkletNode!="function"||!t?.getAudioTracks||![1,2].includes(a)||n?.context!==e)throw new TypeError("Room capture needs Web Audio, a media stream and a destination on the same context");if(i?.aborted)throw Xo();let s=xf.sweep({...r,sampleRate:e.sampleRate}),o=t.getAudioTracks();if(!o.some(b=>b.readyState==="live"))throw new Error("The room capture input has ended");if(!Ic.has(e)){let b=e.audioWorklet.addModule(new URL("./room-impulse-capture-worklet.mjs",ly.url)).catch(y=>{throw Ic.delete(e),y});Ic.set(e,b)}if(await Promise.all([Ic.get(e),e.resume()]),i?.aborted)throw Xo();let l=e.sampleRate,f=Math.ceil((e.currentTime+.25)*l/128)*128,c=s.samples.length,d=e.createMediaStreamSource(t),u=e.createBufferSource(),m=e.createBuffer(1,s.length,l);m.getChannelData(0).set(s.samples.subarray(s.start,s.start+s.length)),u.buffer=m;let g=new AudioWorkletNode(e,"ink-room-impulse-capture",{numberOfInputs:1,numberOfOutputs:1,outputChannelCount:[1],channelCountMode:"max",channelInterpretation:"discrete",processorOptions:{first:f,frames:c,channels:a}}),p,v,x;try{let b=new Promise((_,A)=>{v=()=>A(Xo()),x=()=>A(new Error("Room capture input disconnected")),p=setTimeout(()=>A(new Error("The audio device did not complete the room capture")),c/l*1e3+4e3),o.forEach(w=>w.addEventListener("ended",x)),i?.addEventListener("abort",v,{once:!0}),g.onprocessorerror=()=>A(new Error("The room capture audio processor stopped")),g.port.onmessage=({data:w})=>w.error?A(new Error(w.error)):_(w.samples)});d.connect(g),g.connect(e.destination),u.connect(n),u.start((f+s.start)/l);let y=await b;return{sampleRate:l,channels:a,samples:y,settings:s.settings}}finally{if(clearTimeout(p),o.forEach(b=>b.removeEventListener("ended",x)),i?.removeEventListener("abort",v),u.buffer)try{u.stop()}catch(b){if(b.name!=="InvalidStateError")throw b}u.disconnect(),d.disconnect(),g.disconnect(),g.port.close()}}var uy={solid:[],diagonal:[7,3],dots:[1,4],crosshatch:[6,2,2,2],horizontal:[10,4],vertical:[3,3],checker:[3,2,3,5]};function Bc(e,t,r,a,i){if(i==="square")e.rect(t-a,r-a,2*a,2*a);else if(i==="diamond"||i==="triangle"||i==="hexagon"){let n={triangle:3,diamond:4,hexagon:6}[i];for(let s=0;s<n;s++){let o=-Math.PI/2+s*2*Math.PI/n,l=[t+Math.cos(o)*a,r+Math.sin(o)*a];s?e.lineTo(...l):e.moveTo(...l)}e.closePath()}else e.moveTo(t+a,r),e.arc(t,r,a,0,2*Math.PI),i==="ring"&&(e.moveTo(t+a*.52,r),e.arc(t,r,a*.52,0,2*Math.PI,!0))}function fy(e,t,r){if(t==="solid")return;let a=e.canvas.ownerDocument.createElement("canvas");a.width=a.height=6;let i=a.getContext("2d");if(i.fillStyle=i.strokeStyle=r,i.lineWidth=1.35,t==="dots")i.beginPath(),i.arc(2,2,1.15,0,Math.PI*2),i.fill();else if(t==="checker")i.fillRect(0,0,3,3),i.fillRect(3,3,3,3);else{if(i.beginPath(),t==="horizontal"&&(i.moveTo(0,2.5),i.lineTo(6,2.5)),t==="vertical"&&(i.moveTo(2.5,0),i.lineTo(2.5,6)),t==="diagonal"||t==="crosshatch")for(let n of[-6,0,6])i.moveTo(n,6),i.lineTo(n+6,0),t==="crosshatch"&&(i.moveTo(n,0),i.lineTo(n+6,6));i.stroke()}return e.createPattern(a,"repeat")}function Lc(e,t,r,a){let i=new Map,n=t["pattern-fill"],s=t["pattern-ink"];return{tint(o){return r.monochrome?n:a?.(o)??(r.mark(o)?n:t.point)},fill(o,l,f,{area:c=!1}={}){if(e.fillStyle=l,e.globalAlpha=c?f?.66:.24:1,e.fill(o,"evenodd"),e.globalAlpha=1,!f)return;i.has(f.pattern)||i.set(f.pattern,fy(e,f.pattern,s));let d=i.get(f.pattern);d&&(e.fillStyle=d,e.fill(o,"evenodd"))},dash(o){e.setLineDash(uy[o?.pattern]??[])}}}var dy=`
  :host{display:block;color:var(--ink);font:var(--ink-linked-font,14px system-ui,sans-serif);
    --surface:var(--ink-linked-surface,#132130);--ink:var(--ink-linked-text,#e4edf6);
    --muted:var(--ink-linked-muted,#9fb2c7);--line:var(--ink-linked-border,#2b3d50);
    --accent:var(--ink-linked-selection,#ffc477);background:var(--ink-linked-background,#0c151f);color-scheme:dark}
  *{box-sizing:border-box}
  .shell{max-width:1500px;margin:auto;padding:32px 34px 38px}
  h1,h2,p{margin:0}h1{font-size:clamp(27px,4vw,43px);letter-spacing:-.045em;line-height:1.1}
  h2{font-size:15px;letter-spacing:.015em}
  .top{display:flex;justify-content:space-between;align-items:end;gap:16px;margin-bottom:22px}
  output,.meta,.small{color:var(--muted);font-size:12px}
  .toolbar{display:flex;align-items:end;gap:16px;padding:13px 15px;margin-bottom:17px;border:1px solid var(--line);border-radius:8px;background:var(--surface)}
  label{display:grid;gap:6px;font-size:12px;color:var(--muted)}
  .clock{flex:1;min-width:100px;max-width:540px}.clock span{display:flex;justify-content:space-between}
  input[type=range]{width:100%;accent-color:var(--accent);min-height:30px;margin:0}
  select,button{min-height:32px;background:var(--ink-linked-control,#192a3a);border:1px solid var(--ink-linked-control-border,#3a5167);color:var(--ink);border-radius:5px;font:inherit;padding:4px 10px}
  button{cursor:pointer}button:disabled{opacity:.42;cursor:default}
  .panels{display:grid;grid-template-columns:var(--ink-linked-columns,minmax(0,1.28fr) minmax(0,1fr));gap:16px}
  .panels:has(>section:only-child){grid-template-columns:1fr}
  section{min-width:0;border:1px solid var(--line);border-radius:8px;overflow:hidden;background:var(--surface)}
  .panel-head{height:51px;padding:0 15px;display:flex;align-items:center;justify-content:space-between;gap:10px;border-bottom:1px solid var(--line)}
  canvas{display:block;width:100%;height:var(--ink-linked-canvas-height,300px);touch-action:none}
  canvas[data-view=chart]{height:var(--ink-linked-chart-height,270px)}
  .table-wrap{height:var(--ink-linked-table-height,226px);overflow:auto}
  table{width:100%;border-collapse:collapse;white-space:nowrap;font-size:13px}
  th,td{text-align:left;padding:7px 9px;border-bottom:1px solid var(--line)}
  th{position:sticky;top:0;background:var(--ink-linked-table-header,#192939);color:var(--muted);font-size:11px;font-weight:600}
  td:first-child button{padding:0 4px;min-height:22px;border:0;background:none;text-align:left}
  tr[data-selected=true]{background:var(--ink-linked-selected-row,#594634);color:var(--ink-linked-selected-text,#ffe0ab)}
  tr[data-selected=true] button{color:var(--ink-linked-selected-text,#ffe0ab)}
  .table-controls{height:44px;display:flex;gap:8px;align-items:center;justify-content:flex-end;padding:6px 12px;border-top:1px solid var(--line)}
  .table-controls button{min-height:25px}
  .encoding-legend{display:flex;align-items:center;flex-wrap:wrap;gap:10px 18px;padding:9px 12px;margin:0 0 14px;
    border:1px solid var(--line);border-radius:7px;background:var(--surface)}
  .encoding-legend strong{font-size:12px}
  .encoding-legend ul{display:flex;flex-wrap:wrap;gap:8px 16px;list-style:none;padding:0;margin:0}
  .encoding-legend li{display:flex;align-items:center;gap:5px;font-size:12px}
  [part~=pattern-swatch]{width:23px;height:20px;flex:none;display:inline-block;vertical-align:middle;touch-action:auto}
  .scale{margin:0;padding:9px 13px;border-top:1px solid var(--line);display:grid;gap:4px;font-size:12px}
  .scale>div{display:flex;gap:12px;justify-content:space-between;flex-wrap:wrap}
  .scale dt{font-weight:600}.scale dd{margin:0;display:flex;gap:8px;color:var(--muted);font-variant-numeric:tabular-nums}
  .scale dd span:last-child::before{content:'\u2013';padding-right:8px}
  :is(canvas,button):focus-visible{outline:2px solid var(--ink-linked-focus,#e8f3ff);outline-offset:-3px}
  button[aria-pressed=true]{text-decoration:underline;text-underline-offset:3px}
  .sr-only{position:absolute;width:1px;height:1px;padding:0;overflow:hidden;clip-path:inset(50%);white-space:nowrap}
  [hidden]{display:none!important}
  @media(max-width:760px){.shell{padding:20px 14px}.panels{grid-template-columns:1fr}.toolbar,.top{flex-wrap:wrap}}
`,py={selection:"#ffc477",point:"#6cdadf",grid:"#263a4c",muted:"#9fb2c7","plot-background":"#101b28","plot-font":"11px system-ui,sans-serif",playhead:"#d89445",series:"#527285","pattern-fill":"#e8edf2","pattern-ink":"#26313c",focus:"#f4f8ff"},vv=["scene","map","chart","table"],bv=new WeakMap;function _f(e){let t=e.ownerDocument.defaultView.getComputedStyle(e);return Object.fromEntries(Object.entries(py).map(([r,a])=>[r,t.getPropertyValue("--ink-linked-"+r).trim()||a]))}var Oc=Number.isFinite,kn=e=>e==null?"\u2014":Array.isArray(e)?e.map(kn).join(", "):typeof e=="number"?Number(e.toFixed(2)).toString():String(e),yf=e=>e.shiftKey||e.metaKey||e.ctrlKey?"toggle":"replace",gv={previous:"ArrowLeft",next:"ArrowRight",start:"Home",end:"End",select:"Enter",clear:"Escape"},xv=e=>e.flatMap(t=>[t,...["Shift","Control","Meta"].map(r=>({input:t,modifiers:[r]}))]),hy={records:{previous:["key:ArrowLeft","key:ArrowUp","pad:DPadLeft","pad:DPadUp"],next:["key:ArrowRight","key:ArrowDown","pad:DPadRight","pad:DPadDown"],start:["key:Home"],end:["key:End"],select:[...xv(["key:Enter","key:Space"]),"pad:South"],clear:["key:Escape","pad:East"],point:xv(["mouse:Left","pen:Tip","touch:Contact"])}},Qt=(e,t,r)=>{let a=e.createElement(t);return r!==void 0&&(a.textContent=r),a};function yv(e){let t=1/0,r=1/0,a=-1/0,i=-1/0;for(let s of e)s.every(Oc)&&(t=Math.min(t,s[0]),a=Math.max(a,s[0]),r=Math.min(r,s[1]),i=Math.max(i,s[1]));if(t===1/0)return[[0,1],[0,1]];let n=(s,o)=>s===o?[s-.5,s+.5]:[s,o];return[n(t,a),n(r,i)]}function wf(e,t){if(!e)return;if(e.type==="GeometryCollection")return e.geometries.forEach(a=>wf(a,t));function r(a){typeof a[0]=="number"?t(a):a.forEach(r)}r(e.coordinates)}function kv(e,t){let r=Math.max(1,Math.round(e.clientWidth)),a=Math.max(1,Math.round(e.clientHeight));e.width!==r&&(e.width=r),e.height!==a&&(e.height=a);let i=e.getContext("2d");return i.fillStyle=t["plot-background"],i.fillRect(0,0,r,a),i.font=t["plot-font"],{ctx:i,width:r,height:a}}function my(e,t,r,a,i,{connect:n,color:s,brush:o,encoding:l,focusRow:f}){let c=_f(e),{selection:d,grid:u,muted:m,playhead:g,series:p}=c,{ctx:v,width:x,height:b}=kv(e,c),y=56,_=x-20,A=22,w=b-43,k=Lc(v,c,l,s),[[T,R],[h,E]]=r,F=M=>y+(M-T)/(R-T)*(_-y),B=M=>w-(M-h)/(E-h)*(w-A);v.strokeStyle=u,v.fillStyle=m;for(let M=0;M<=4;M++){let S=y+(_-y)*M/4,I=w-(w-A)*M/4;v.beginPath(),v.moveTo(S,A),v.lineTo(S,w),v.moveTo(y,I),v.lineTo(_,I),v.stroke(),v.textAlign="center",v.fillText(kn(T+(R-T)*M/4),S,w+17),v.textAlign="right",v.fillText(kn(h+(E-h)*M/4),y-8,I+3)}v.textAlign="center",v.fillText(a[0],(y+_)/2,b-8),v.save(),v.translate(14,(A+w)/2),v.rotate(-Math.PI/2),v.fillText(a[1],0,0),v.restore(),Oc(i)&&i>=T&&i<=R&&(v.strokeStyle=g,v.setLineDash([4,4]),v.beginPath(),v.moveTo(F(i),A),v.lineTo(F(i),w),v.stroke(),v.setLineDash([])),n&&t.length>1&&(v.strokeStyle=p,v.beginPath(),t.forEach((M,S)=>S?v.lineTo(F(M.x),B(M.y)):v.moveTo(F(M.x),B(M.y))),v.stroke());let z=t.map(M=>({...M,px:F(M.x),py:B(M.y)}));for(let M of[...z].sort((S,I)=>Number(S.selected)-Number(I.selected))){let S=l.mark(M.ref),I=S?7:M.selected?6:3.4,D=new Path2D;Bc(D,M.px,M.py,I,S?.symbol),k.fill(D,S||!M.selected?k.tint(M.ref):d,S),S&&(v.strokeStyle=c["pattern-ink"],v.stroke(D),S.code&&(v.textAlign="left",v.fillStyle=c.focus,v.fillText(S.code,M.px+I+4,M.py-5))),M.selected&&(v.strokeStyle=d,v.lineWidth=1.6,v.beginPath(),v.arc(M.px,M.py,S?11:9,0,2*Math.PI),v.stroke(),v.lineWidth=1),M.ref.row===f&&Tv(v,c,M.px,M.py,S?14:12)}if(o){let[M,S]=o,I=Math.min(M[0],S[0]),D=Math.min(M[1],S[1]),L=Math.abs(M[0]-S[0]),P=Math.abs(M[1]-S[1]);v.fillStyle=d,v.globalAlpha=.15,v.fillRect(I,D,L,P),v.globalAlpha=1,v.strokeStyle=d,v.strokeRect(I,D,L,P)}return z}function Tv(e,t,r,a,i){e.save(),e.setLineDash([3,2]),e.strokeStyle=t.focus,e.lineWidth=1.5,e.strokeRect(r-i,a-i,i*2,i*2),e.restore()}function vy(e,t,r,{color:a,encoding:i,focusRow:n}){let s=_f(e),{selection:o,grid:l}=s,{ctx:f,width:c,height:d}=kv(e,s),[[u,m],[g,p]]=r,v=24,x=Lc(f,s,i,a),b=Math.max(.001,Math.min((c-2*v)/(m-u),(d-2*v)/(p-g))),y=([w,k])=>[c*.5+(w-(u+m)*.5)*b,d*.5-(k-(g+p)*.5)*b];f.strokeStyle=l,f.beginPath();for(let w=0;w<=8;w++){let k=c*w/8+.5,T=d*w/8+.5;f.moveTo(k,0),f.lineTo(k,d),f.moveTo(0,T),f.lineTo(c,T)}f.stroke();let _=[];function A(w,k,T){if(w.type==="GeometryCollection"){w.geometries.forEach(P=>A(P,k,T));return}let R=new Path2D,h=w.coordinates,E=i.mark(k),F=[];function B(P){let[j,U]=y(P);F.push([j,U]),Bc(R,j,U,E?7:T?6:4,E?.symbol)}function z(P,j=!1){P.forEach((U,O)=>O?R.lineTo(...y(U)):R.moveTo(...y(U))),j&&R.closePath()}function M(P){P.forEach(j=>z(j,!0))}({Point:B,MultiPoint:P=>P.forEach(B),LineString:z,MultiLineString:P=>P.forEach(j=>z(j)),Polygon:M,MultiPolygon:P=>P.forEach(M)})[w.type]?.(h);let I=w.type.includes("Polygon"),D=I||w.type.includes("Point"),L=T&&!E?o:x.tint(k);f.strokeStyle=T?o:D&&E?s["pattern-ink"]:L,f.lineWidth=T?2.6:1.5,D?x.fill(R,L,E,{area:I}):x.dash(E),f.stroke(R),f.setLineDash([]),E?.code&&!F.length&&wf(w,P=>{F.length||F.push(y(P))});for(let[P,j]of F)E?.code&&(f.textAlign="left",f.fillStyle=s.focus,f.fillText(E.code,P+10,j-6)),T&&(f.strokeStyle=o,f.beginPath(),f.arc(P,j,11,0,2*Math.PI),f.stroke()),k.row===n&&Tv(f,s,P,j,14);k.row===n&&!F.length&&(f.strokeStyle=s.focus,f.setLineDash([2,2]),f.lineWidth=2,f.stroke(R),f.setLineDash([])),_.push({p:R,ref:k,fill:D})}return[...t].sort((w,k)=>Number(w.selected)-Number(k.selected)).forEach(w=>A(w.geometry,w.ref,w.selected)),w=>(f.lineWidth=10,_.findLast(({p:k,fill:T})=>T&&f.isPointInPath(k,...w,"evenodd")||f.isPointInStroke(k,...w))?.ref)}function _v(e,t,r){let a=Qt(e,"canvas");a.width=23,a.height=20,a.setAttribute("aria-hidden","true"),a.setAttribute("part","pattern-swatch");let i=a.getContext("2d"),n=new Path2D;return Bc(n,11.5,10,8,r.symbol),Lc(i,t,{}).fill(n,t["pattern-fill"],r),i.strokeStyle=t["pattern-ink"],i.stroke(n),a}function wv(e,t,r,a,i={}){let n=r.map(([s,o],l)=>{let f=Qt(e,"div"),c=Qt(e,"dd"),[d,u]=a[l],m=u==="$time"?{min:"Start",max:"End"}:{min:"Min",max:"Max"},g=i[l===0?"x":"y"]??{};for(let[p,v]of[["min",s],["max",o]]){let x=(g[p]??m[p])+" "+String(Number(v.toPrecision(10))),b=Qt(e,"span",x);b.setAttribute("part","scale-endpoint "+p+"-endpoint"),c.append(b)}return f.append(Qt(e,"dt",d),c),f});t.replaceChildren(...n)}function by(e,t,r,[a,i]){let n=or(e,t,r.width,r.height),{eye:s,right:o,up:l,back:f}=Or(n),c=(2*a/r.clientWidth-1)*n.tangent*n.aspect,d=(1-2*i/r.clientHeight)*n.tangent,u=(m,g)=>m.map((p,v)=>p+(c*o[v]+d*l[v])*g);return n.ortho?{origin:u(s,1).map((m,g)=>m-n.clipNear*f[g]),direction:f.map(m=>-m),maxDistance:n.clipFar-n.clipNear}:{origin:u(s,n.clipNear).map((m,g)=>m-n.clipNear*f[g]),direction:u(f.map(m=>-m),1),maxDistance:(n.clipFar-n.clipNear)*Math.hypot(1,c,d)}}function Ev(e,{toolkit:t,session:r,chart:a,map:i={},table:n={},scene:s,title:o="Linked views",filterBy:l,timeRange:f=r?.timeRange,timeStep:c=.01,color:d,panels:u=vv,labels:m={},controls:g={},stylesheet:p="",defaultStyles:v=!0,encoding:x,input:b={}}={}){if(!Array.isArray(u)||!u.length||new Set(u).size!==u.length||!Array.from(u).every(ue=>vv.includes(ue))||typeof p!="string"||typeof v!="boolean")throw new TypeError("Invalid linked panel layout or stylesheet");let y=ue=>u.includes(ue),_=g.keyboard!==!1;if(!r?.subscribe||y("chart")&&!a||y("scene")&&(!s?.world||!t?.KIT))throw new TypeError("Linked panels need a session, chart axes for a chart, and a world and toolkit for a scene");if(f&&(!Array.isArray(f)||f.length!==2||!f.every(Oc)||f[1]<f[0]||!Oc(c)||c<=0))throw new TypeError("Invalid linked time range");let{columns:A}=r.description,w=n.pageSize??10,k=n.columns??Object.keys(A);if(l&&!Object.hasOwn(A,l))throw new TypeError("Unknown filter column");if(y("table")&&(!k.length||!Number.isSafeInteger(w)||w<1||w>100))throw new TypeError("Invalid linked table columns or page size");let T=r.encoding(x);y("chart")&&r.chart(a),y("map")&&r.map(i),y("table")&&r.table({columns:k,limit:1});let R=e.ownerDocument,h=R.defaultView,E=bv.get(e)??e.attachShadow({mode:"open"});if(E.childElementCount)throw new Error("This host already has mounted linked views");bv.set(e,E),E.innerHTML=`<div class="shell" part="shell">
    <header class="top" part="header"><h1 part="title"></h1><output class="summary" part="summary" aria-live="polite"></output></header>
    <div class="toolbar" part="toolbar"><label class="filter" part="filter"><span data-label="filter">Filter</span>
      <select part="filter-input" aria-label="Filter records"></select></label>
      <label class="clock" part="clock"><span><span data-label="time">Time</span><output part="time-value"></output></span>
        <input part="time-slider" type="range" aria-label="Scene time in seconds"></label>
      <button class="clear" part="clear-selection" data-label="clear">Clear selection</button></div>
    <div class="encoding-legend" part="encoding-legend"><strong id="encoding-title"></strong>
      <ul aria-labelledby="encoding-title" part="encoding-items"></ul></div>
    <p class="sr-only" id="keyboard-help" part="keyboard-help">Use arrow keys to move between records.
      Home and End jump to the first or last record. Press Enter or Space to select, or hold Shift to toggle selection. Press Escape to clear selection.</p>
    <output class="sr-only" role="status" aria-live="polite" part="record-status"></output>
    <div class="panels" part="panels">
      <section data-panel="scene" part="panel scene-panel"><div class="panel-head" part="panel-header"><h2 data-label="scene">Scene</h2>
        <span class="meta" part="panel-detail" data-label="world">World view</span></div>
        <canvas data-view="scene" part="canvas scene-canvas" aria-label="3D scene"></canvas></section>
      <section data-panel="map" part="panel map-panel"><div class="panel-head" part="panel-header"><h2 data-label="map">Map</h2>
        <span class="meta map-meta" part="panel-detail"></span></div>
        <canvas data-view="map" part="canvas map-canvas" aria-label="Spatial map"></canvas>
        <dl class="scale" id="map-scale" part="scale map-scale"></dl></section>
      <section data-panel="chart" part="panel chart-panel"><div class="panel-head" part="panel-header"><h2 data-label="chart">Chart</h2>
        <span class="meta chart-meta" part="panel-detail"></span></div>
        <canvas data-view="chart" part="canvas chart-canvas" aria-label="Data chart"></canvas>
        <dl class="scale" id="chart-scale" part="scale chart-scale"></dl></section>
      <section data-panel="table" part="panel table-panel"><div class="panel-head" part="panel-header"><h2 data-label="table">Records</h2>
        <span class="meta record-meta" part="panel-detail"></span></div>
        <div class="table-wrap" part="table-scroll"><table part="table" tabindex="-1">
          <caption class="sr-only" part="table-caption"></caption>
          <thead part="table-header"></thead><tbody part="table-body"></tbody></table></div>
        <div class="table-controls" part="pagination"><button class="prev" part="previous-page" aria-label="Previous records">\u2039</button>
          <span class="small page" part="page"></span><button class="next" part="next-page" aria-label="Next records">\u203A</button></div></section>
    </div></div>`,v&&E.prepend(Qt(R,"style",dy)),p&&E.append(Qt(R,"style",p));let F=ue=>E.querySelector(ue),B=ue=>F(`[data-view="${ue}"]`);F(".panels").replaceChildren(...u.map(ue=>F(`[data-panel="${ue}"]`))),F("h1").textContent=o;for(let ue of E.querySelectorAll("[data-label]"))Object.hasOwn(m,ue.dataset.label)&&(ue.textContent=m[ue.dataset.label]);let z=ue=>ue==="$time"?"Time \xB7 s":[ue,A[ue]?.units].filter(Boolean).join(" \xB7 ");y("chart")&&(F(".chart-meta").textContent=z(a.y)),y("map")&&(F(".map-meta").textContent=i.coordinates?.join(" / ")??(i.plane??"xz").toUpperCase()),F("#keyboard-help").hidden=!_;let M=F('[part="record-status"]'),S=F(".encoding-legend");S.hidden=g.legend===!1||!T.entries.length,F("#encoding-title").textContent=m.encoding??T.category??"";let I,D,L=new Map;function P(){if(!T.entries.length)return;let ue=_f(e),ee=ue["pattern-fill"]+"/"+ue["pattern-ink"];ee!==I&&(I=ee,D=ue,L.clear(),S.hidden||S.querySelector("ul").replaceChildren(...T.entries.map(ve=>{let Le=Qt(R,"li");return Le.setAttribute("part","encoding-item"),Le.append(_v(R,ue,ve),Qt(R,"span",ve.code===void 0?ve.label:ve.code+" \xB7 "+ve.label)),Le})))}function j(ue){let ee=ue.pattern+"/"+ue.symbol;L.has(ee)||L.set(ee,_v(R,D,ue).toDataURL());let ve=Qt(R,"img");return ve.src=L.get(ee),ve.alt="",ve.width=23,ve.height=20,ve.setAttribute("aria-hidden","true"),ve.setAttribute("part","pattern-swatch"),ve}let U=B("chart"),O=B("map"),q=B("scene"),W;try{q&&(W=en(q,{toolkit:t}))}catch(ue){throw E.replaceChildren(),ue}let Y=F("select"),K=F("input"),ae=l?Array.from(new Set(r.records.map(ue=>ue.record[l]).filter(ue=>["string","number","boolean"].includes(typeof ue)))):[];F(".filter").hidden=!l||g.filter===!1;let te=(ue,ee)=>{let ve=Qt(R,"option",ue);return ve.value=ee,Y.append(ve),ve};te(m.allRecords??"All records",""),ae.forEach((ue,ee)=>te(kn(ue),String(ee)));let pe=te(m.customFilter??"Custom filter","custom");pe.disabled=!0,F(".clock").hidden=!f||g.time===!1,F(".clear").hidden=g.clear===!1,F(".toolbar").hidden=[".filter",".clock",".clear"].every(ue=>F(ue).hidden),f&&(K.min=f[0],K.max=f[1],K.step=c);let oe=U&&yv(r.records.map(ue=>[a.x==="$time"?ue.time:ue.record[a.x],ue.record[a.y]])),$=[],ne={xy:[0,1],xz:[0,2],yz:[1,2]}[i.plane??"xz"];if(O)for(let ue of r.records)i.coordinates?$.push(i.coordinates.map(ee=>ue.record[ee])):wf(ue.geometry,ee=>$.push(ne.map(ve=>ee[ve])));let G=yv($);if(U){let ue=F("#chart-scale");ue.hidden=g.scales===!1,wv(R,ue,oe,[[z(a.x),a.x],[z(a.y),a.y]],a.scaleLabels)}if(O){let ue=F("#map-scale");ue.hidden=g.scales===!1;let ee=i.coordinates?i.coordinates.map(ve=>[z(ve),ve]):Array.from((i.plane??"xz").toUpperCase(),ve=>[ve+" \xB7 world units",ve]);wv(R,ue,G,ee,i.scaleLabels)}let J=F("tbody");if(J){F("caption").textContent=n.caption??m.table??"Records";let ue=Qt(R,"tr");for(let ee of k){let ve=Qt(R,"th",z(ee));ve.scope="col",ue.append(ve)}F("thead").append(ue)}let X=0,re=0,V=0,Z=!1,H,Q,Se,ge,xe=[],ye=()=>{},Te,Fe,Re={};function Oe(ue){Fe=ue.row,J&&(X=Math.floor(r.snapshot().visible.findIndex(ee=>ee.ref.row===Fe)/w))}let je=(ue,ee)=>{ue&&(Oe(ue),r.update({selection:[ue],mode:yf(ee)}),Ue())},de=(ue,ee)=>{let ve=ee.getBoundingClientRect();return[ue.clientX-ve.left,ue.clientY-ve.top]},Ue=()=>{!re&&!Z&&(re=h.requestAnimationFrame(me))};function Ce(ue,ee){if(ue==="chart")return r.chart(a,ee).map(ve=>ve.ref);if(ue==="map")return r.map(i,ee).map(ve=>ve.ref);if(ue==="scene"){let ve=Se?.dataMarks?.list({limit:2e4}).marks??[],Le=new Set(ve.filter(Ae=>Ae.status==="visible"&&Ae.source?.dataset===r.description.id).map(Ae=>Ae.source.row));return ee.visible.filter(Ae=>Le.has(Ae.ref.row)).map(Ae=>Ae.ref)}return ee.visible.map(ve=>ve.ref)}function ke(ue,ee){if(!ue)return;Oe(ue);let ve=T.mark(ue)?.label,Le=r.snapshot().selection.some(Ae=>Ae.row===Fe);M.textContent=[T.name(ue),ve,"Record "+(ee.indexOf(ue)+1)+" of "+ee.length,Le?"Selected":"Unselected"].filter(Boolean).join(". "),Ue()}function _e(ue,ee,ve=ue.key){let Le={ArrowLeft:-1,ArrowUp:-1,ArrowRight:1,ArrowDown:1};if(!Object.hasOwn(Le,ve)&&!["Home","End","Enter"," ","Escape"].includes(ve))return;let Ae=Ce(ee,r.snapshot());if(ve==="Escape"&&(ue.preventDefault(),r.update({selection:[]}),Ae.length||(M.textContent="No matching records in this view")),!Ae.length)return;ue.preventDefault();let Ge=Ae.findIndex(ot=>ot.row===Fe),We;Object.hasOwn(Le,ve)?We=Ge<0?0:Math.max(0,Math.min(Ae.length-1,Ge+Le[ve])):We=ve==="Home"?0:ve==="End"?Ae.length-1:Math.max(0,Ge);let et=Ae[We];(ve==="Enter"||ve===" ")&&je(et,ue),ke(et,Ae)}if(_){for(let ue of[U,O,q])if(ue){let ee=ue.dataset.view;ue.tabIndex=0,ue.setAttribute("aria-describedby",["keyboard-help",...(ee==="chart"||ee==="map")&&g.scales!==!1?[ee+"-scale"]:[]].join(" ")),b?.[ee]||(ue.onkeydown=ve=>_e(ve,ee)),ue.onfocus=()=>{let ve=Ce(ee,r.snapshot()),Le=ve.find(Ae=>Ae.row===Fe)??ve[0];Le?ke(Le,ve):M.textContent="No matching records in this view"},ue.onblur=Ue}}function me(){if(re=0,Z)return;let ue=r.snapshot(),{time:ee,selection:ve,visible:Le}=ue;if(P(),F(".summary").textContent=Le.length+" / "+r.records.length+" records \xB7 "+ve.length+" selected",F(".clock output").textContent=kn(ee)+" s",K.value=ee,F(".clear").disabled=!ve.length,l){let We=ue.filter,et=We?.path?.length===1&&We.path[0]===l&&(We.op??"eq")==="eq"?ae.indexOf(We.value):-1;pe.hidden=!We||et>=0,Y.value=et>=0?String(et):We?"custom":""}let Ae=E.activeElement,Ge=_&&(Ae?.dataset.view||J?.contains(Ae))?Fe:void 0;if(U&&(xe=my(U,r.chart(a,ue),oe,[z(a.x),z(a.y)],a.x==="$time"?ee:void 0,{connect:a.connect,color:d,brush:Te,encoding:T,focusRow:Ge})),O&&(ye=vy(O,r.map(i,ue),G,{color:d,encoding:T,focusRow:Ge})),J){X=Math.max(0,Math.min(X,Math.ceil(Le.length/w)-1));let We=r.table({columns:k,offset:X*w,limit:w},ue),et=J.contains(Ae)?Ae.dataset.row:void 0,ot=We.rows.find(Be=>Be.ref.row===Fe)?.ref??We.rows[0]?.ref;if(J.replaceChildren(...We.rows.map(Be=>{let De=Qt(R,"tr");return De.dataset.selected=Be.selected,De.setAttribute("part",Be.selected?"row selected-row":"row"),Be.values.forEach((lt,gt)=>{let mt=Qt(R,"td");if(mt.setAttribute("part","cell"),gt===0){let dt=Qt(R,"button",kn(lt));dt.type="button",dt.setAttribute("part","record"),dt.dataset.row=Be.ref.row,dt.setAttribute("aria-pressed",String(Be.selected));let At=T.mark(Be.ref);if(At&&dt.prepend(j(At)),At?.code){let St=Qt(R,"span",At.code+" ");St.setAttribute("aria-hidden","true"),dt.insertBefore(St,dt.lastChild)}(At||T.label!==void 0)&&dt.setAttribute("aria-label",[T.label===void 0?kn(lt):T.name(Be.ref),At?.label].filter(Boolean).join(". ")),dt.onclick=St=>je(Be.ref,St),_&&(dt.tabIndex=Be.ref===ot?0:-1,dt.onkeydown=St=>_e(St,"table"),dt.onfocus=()=>{Fe!==Be.ref.row&&(Fe=Be.ref.row,Ue())}),mt.append(dt)}else mt.textContent=kn(lt);De.append(mt)}),De})),!We.rows.length){let Be=Qt(R,"tr"),De=Qt(R,"td",m.empty??"No matching records");De.colSpan=k.length,Be.append(De),J.append(Be)}et!==void 0&&(J.querySelector(`button[data-row="${_?ot?.row:et}"]`)??F("table")).focus({preventScroll:!0}),F(".record-meta").textContent=String(We.total),F(".prev").disabled=X===0,F(".next").disabled=(X+1)*w>=We.total,F(".page").textContent=We.total?X*w+1+"\u2013"+Math.min(We.total,(X+1)*w):"0"}if(q){let We=Math.max(1,q.clientWidth),et=Math.max(1,q.clientHeight);(H!==ue||ge.width!==We||ge.height!==et)&&(H!==ue&&(Q=typeof s.world=="function"?s.world(ue):s.world,Se=r.scene(Q,ue,{highlight:s.highlight})),ge={raw:!0,...typeof s.frame=="function"?s.frame(ue):s.frame,time:ee,width:We,height:et},W.render(Se,ge),H=ue)}}Y.onchange=()=>{X=0,r.update({filter:Y.value===""?null:{path:[l],value:ae[Number(Y.value)]}})},K.oninput=()=>r.update({time:Number(K.value)}),F(".clear").onclick=()=>r.update({selection:[]}),y("table")&&(F(".prev").onclick=()=>{X--,Ue()},F(".next").onclick=()=>{X++,Ue()});function Ne(ue){Te=[ue,ue]}function st(ue){Te&&(Te[1]=ue,Ue())}function tt(){Te=void 0,Ue()}function Ve(ue){if(!Te)return;let[ee]=Te,ve=de(ue,U);if(Te=void 0,Math.hypot(ee[0]-ve[0],ee[1]-ve[1])>5){let Le=xe.filter(Ae=>Ae.px>=Math.min(ee[0],ve[0])&&Ae.px<=Math.max(ee[0],ve[0])&&Ae.py>=Math.min(ee[1],ve[1])&&Ae.py<=Math.max(ee[1],ve[1])).map(Ae=>Ae.ref);r.update({selection:Le,mode:yf(ue)})}else{let Le=10,Ae;for(let Ge of xe){let We=Math.hypot(Ge.px-ve[0],Ge.py-ve[1]);We<Le&&(Le=We,Ae=Ge.ref)}je(Ae,ue)}Ue()}U&&!b?.chart&&(U.onpointerdown=ue=>{ue.button===0&&(Ne(de(ue,U)),U.setPointerCapture(ue.pointerId))},U.onpointermove=ue=>st(de(ue,U)),U.onpointercancel=tt,U.onpointerup=Ve);let Ke=ue=>je(ye(de(ue,O)),ue),Xe=ue=>{Se&&ge&&r.pick(W.pick(Se,by(Se,ge,q,de(ue,q)),ge).dominant,{mode:yf(ue)})};O&&!b?.map&&(O.onclick=Ke),q&&!b?.scene&&(q.onclick=Xe);function ut(){!V&&!Z&&(V=h.requestAnimationFrame(()=>{V=0;let ue=!1;for(let ee of Object.values(Re))ue=ee.poll().focused||ue;ue&&ut()}))}try{for(let[ue,ee]of Object.entries({chart:U,map:O,scene:q})){let ve=b?.[ue];if(!ee||!ve)continue;let Le;Re[ue]=wn(ee,{contexts:hy,...ve,toolkit:t,onFocus(Ae){Ae&&ut(),ve.onFocus?.(Ae)},onAction(Ae){let Ge=Object.hasOwn(gv,Ae.action)&&gv[Ae.action];if(Ge&&(Ae.phase==="press"||Ae.phase==="repeat")){let{shiftKey:We,ctrlKey:et,metaKey:ot}=Ae.event??{};_e({shiftKey:We,ctrlKey:et,metaKey:ot,preventDefault(){}},ue,Ge)}ve.onAction?.(Ae)},onPointer(Ae){Ae.action==="point"&&(Ae.phase==="start"&&Le===void 0?(Le=Ae.id,ue==="chart"&&Ne(Ae.point)):Le===Ae.id&&(Ae.phase==="move"&&ue==="chart"&&st(Ae.point),(Ae.phase==="cancel"||Ae.phase==="end")&&(Le=void 0,ue==="chart"?Ae.phase==="end"?Ve(Ae.event):tt():Ae.phase==="end"&&(ue==="map"?Ke:Xe)(Ae.event)))),ve.onPointer?.(Ae)}})}}catch(ue){Z=!0;for(let ee of Object.values(Re))ee.dispose();throw h.cancelAnimationFrame(V),h.cancelAnimationFrame(re),W?.dispose(),E.replaceChildren(),ue}let ie=r.subscribe(Ue),Pe=new h.ResizeObserver(Ue);Pe.observe(e);for(let ue of[U,O,q])ue&&Pe.observe(ue);return Object.freeze({input:Object.freeze(Re),render(){h.cancelAnimationFrame(re),H=void 0,me()},destroy(){if(!Z){Z=!0,ie(),Pe.disconnect(),h.cancelAnimationFrame(re),h.cancelAnimationFrame(V);for(let ue of Object.values(Re))ue.dispose();W?.dispose(),E.replaceChildren()}}})}var gy={uniforms:`
uniform int u_compareMode, u_compareChannel, u_compareAxis;
uniform vec2 u_compareView;
uniform vec4 u_compareCurve;
uniform vec3 u_compareNegative, u_comparePositive;
vec3 comparisonLinear(vec3 value) {
  return mix(pow((value + .055) / 1.055, vec3(2.4)), value / 12.92, lessThanEqual(value, vec3(.04045)));
}
float comparisonLuma(vec3 color) { return dot(color, vec3(.2126, .7152, .0722)); }
float comparisonValue(vec4 color) {
  vec3 linear = comparisonLinear(color.rgb) * color.a;
  return u_compareChannel == 0 ? comparisonLuma(linear) : linear[u_compareChannel - 1];
}
`,source:`
    if (u_compareMode == 0) {
      float x = gl_FragCoord.x, split = u_size.x - u_compareView.x;
      if (x >= u_compareView.x && x < split) return vec4(.09, .12, .16, 1.0);
      vec4 src = x < u_compareView.x ? sourceFrom(vec2(x / u_compareView.x, uv.y))
        : sourceTo(vec2((x - split) / u_compareView.x, uv.y));
      return vec4(src.rgb * src.a, 1.0);
    }
    vec4 a = sourceFrom(uv), b = sourceTo(uv);
    if (u_compareMode == 1) {
      float at = u_compareAxis == 0 ? uv.x : 1.0 - uv.y;
      vec4 src = at < u_value ? a : b;
      return vec4(src.rgb * src.a, 1.0);
    }
    float delta = comparisonValue(b) - comparisonValue(a);
    float gray = comparisonLuma(a.rgb) * a.a * u_compareCurve.w;
    float amount = clamp((abs(delta) - u_compareCurve.y) * u_compareCurve.x, 0.0, 1.0) * u_compareCurve.z;
    vec3 ink = delta < 0.0 ? u_compareNegative : u_comparePositive;
    return vec4(mix(vec3(gray), ink, amount), 1.0);
  `},Ho=["left","right"],xy=["side-by-side","swipe","difference"],yy=["luminance","red","green","blue"];function _y(e,t){if(!e?.world)throw new TypeError("Comparison renderer needs a world for each source");let r=typeof e.world=="function"?e.world(t):e.world,a=typeof e.frame=="function"?e.frame(t,r):e.frame;return{world:r,frame:{...a,time:t.time}}}function jc(e,{toolkit:t,contextAttributes:r}={}){let a=t?.KIT?.comparison;if(!a)throw new TypeError("Comparison rendering needs the Ink Studio toolkit");let i={},n;try{for(let m of Ho)i[m]=en(e,{toolkit:t,contextAttributes:r});n=$i(e,{contextAttributes:r}),n.registerShader("comparison-view",gy)}catch(m){throw i.left?.dispose(),i.right?.dispose(),n?.dispose(),m}let s={},o,l=!1,f=()=>{o=void 0};e.addEventListener?.("webglcontextlost",f);function c(){if(l)throw new Error("The comparison renderer has been disposed")}function d(m,g,{width:p=e.width,height:v=e.height}={}){c();let{mode:x}=a.settings(g),b=a.dimensions(p,v,x);if(!Number.isFinite(g?.time??0))throw new TypeError("Comparison time must be finite");let y={...g,time:g?.time??0},_=y.cameraSource??"left";if(!Ho.includes(_))throw new TypeError("Comparison camera source must be left or right");let A=Object.fromEntries(Ho.map(R=>[R,_y(m?.[R],y)])),w=A[_],k=w.frame,T=Hn(w.world,y.camera?{...k,camera:{...k.camera,...y.camera},cameraSnapshot:void 0}:k,b.width,b.height);o=void 0;for(let R of Ho){let h=s[R];h?(h.width!==b.width||h.height!==b.height)&&h.resize(b.width,b.height):(h=s[R]=n.createTarget(b.width,b.height),n.setSource(R,h));let{world:E,frame:F}=A[R];i[R].render(E,{...F,cameraSnapshot:T,width:b.width,height:b.height,target:h})}return o={width:b.width,height:b.height,camera:T},T}function u(m,{target:g,width:p=g?.width??e.width,height:v=g?.height??e.height}={}){c();let{mode:x,divider:b,axis:y,difference:_}=a.settings(m),A=a.dimensions(p,v,x);if(o?.width!==A.width||o?.height!==A.height)throw new RangeError("Capture both views at the current comparison dimensions first");let{channel:w,gain:k,deadband:T,opacity:R,context:h,negative:E,positive:F}=_;return n.draw({shader:"comparison-view",from:"left",to:"right",value:b,phase:0,progress:0,time:m?.time??0},{target:g,width:p,height:v,uniforms:{u_compareMode:xy.indexOf(x),u_compareChannel:yy.indexOf(w),u_compareAxis:+(y==="y"),u_compareView:[A.width,A.height],u_compareCurve:[k,T,R,h],u_compareNegative:a.color(E),u_comparePositive:a.color(F)}}),o.camera}return Object.freeze({capture:d,present:u,render(m,g,p){let v={...p,width:p?.width??p?.target?.width??e.width,height:p?.height??p?.target?.height??e.height};return d(m,g,v),u(g,v)},dispose(){if(!l){l=!0;for(let m of Ho)i[m].dispose();n.dispose(),e.removeEventListener?.("webglcontextlost",f),o=void 0}}})}var wy=`
<style>
  .icp { --paper:#ece3d0; --muted:#bac0bd; --line:#3e454a; --panel:#20272c; --well:#171e22;
    --before:#49d2e9; --after:#f675b7; color:var(--paper); font:14px/1.5 system-ui,sans-serif; }
  .icp * { box-sizing:border-box; }
  .icp-toolbar, .icp-transport { display:flex; align-items:center; flex-wrap:wrap; gap:10px 16px; }
  .icp-toolbar { padding:14px 0; border-block:1px solid var(--line); }
  .icp-toolbar label, .icp-transport label { display:inline-flex; align-items:center; gap:7px; }
  .icp-toolbar label:nth-last-child(2) { margin-left:auto; }
  .icp button,.icp select { border:1px solid #6a6d66; border-radius:4px; padding:6px 9px;
    background:#30393b; color:var(--paper); font:inherit; }
  .icp button { cursor:pointer; min-height:36px; }
  .icp button:disabled { opacity:.45; cursor:default; }
  .icp :focus-visible { outline:2px solid #ecc185; outline-offset:3px; }
  .icp input { accent-color:#ecc185; }
  .icp-panels { display:grid; grid-template-columns:minmax(0,1fr) minmax(175px,215px); gap:15px; margin-top:15px; }
  .icp section { min-width:0; background:var(--panel); border:1px solid var(--line); }
  .icp h2 { font-size:15px; font-weight:550; margin:0; }
  .icp-heading { display:flex; gap:8px; justify-content:space-between; align-items:baseline; padding:12px 15px; }
  .icp-heading p { margin:0; color:var(--muted); font:12px ui-monospace,monospace; white-space:nowrap; }
  .icp-well { overflow:auto; min-height:175px; padding:17px; display:flex;
    background:repeating-conic-gradient(#151d22 0% 25%,#1b252b 0% 50%) 0/16px 16px; }
  .icp-well[data-stage] { min-height:350px; }
  .icp canvas { image-rendering:pixelated; display:block; flex:none; margin:auto; }
  .icp [data-onion] { cursor:crosshair; }
  .icp-metrics { margin:0; padding:13px 15px 15px; display:grid; gap:4px; color:var(--muted);
    font:12px/1.6 ui-monospace,monospace; }
  .icp-metrics div { display:flex; flex-wrap:wrap; justify-content:space-between; gap:0 9px; }
  .icp-metrics dd { margin:0; color:var(--paper); }
  .icp [data-before] { color:var(--before); }
  .icp [data-after] { color:var(--after); }
  .icp-pixel { border-top:1px solid var(--line); padding:10px 15px; color:var(--muted);
    font:12px/1.5 ui-monospace,monospace; min-height:39px; display:block; overflow-wrap:anywhere; }
  .icp-transport { border-bottom:1px solid var(--line); padding:13px 0; }
  .icp-transport label { flex:1; min-width:190px; }
  .icp-transport input { width:100%; }
  .icp-transport output { min-width:108px; font:12px ui-monospace,monospace; color:var(--muted); }
  @media (max-width:680px) {
    .icp-panels { grid-template-columns:1fr; }
    .icp-well[data-stage] { min-height:240px; }
    .icp-toolbar label:nth-last-child(2) { margin-left:0; }
  }
</style>
<div class="icp">
  <div class="icp-toolbar">
    <label><input data-previous type="checkbox" checked> Previous skin</label>
    <label><input data-next type="checkbox" checked> Next skin</label>
    <label><input data-difference type="checkbox" checked> Changes only</label>
    <label>Neighbors <select data-neighbors><option value="drawings">Distinct drawings</option><option value="frames">Export frames</option></select></label>
    <label>Zoom <select data-zoom><option value="1">1\xD7</option><option value="2">2\xD7</option><option value="3">3\xD7</option><option value="4">4\xD7</option><option value="6">6\xD7</option><option value="8">8\xD7</option></select></label>
  </div>
  <div class="icp-panels">
    <section aria-label="Onion skin">
      <div class="icp-heading"><h2>Onion skin</h2><p data-overlay-size></p></div>
      <div class="icp-well" data-stage><canvas data-onion aria-label="Current cel with colored onion skins"></canvas></div>
      <output data-pixel class="icp-pixel">Point at a pixel to inspect it.</output>
    </section>
    <section aria-label="Native export">
      <div class="icp-heading"><h2>Native export</h2><p>1\xD7</p></div>
      <div class="icp-well"><canvas data-native aria-label="Clean export at one CSS pixel per art pixel"></canvas></div>
      <dl class="icp-metrics">
        <div><dt>Dimensions</dt><dd data-size></dd></div>
        <div><dt>Previous <span data-before>skin</span></dt><dd data-before-frame></dd></div>
        <div><dt>Next <span data-after>skin</span></dt><dd data-after-frame></dd></div>
      </dl>
    </section>
  </div>
  <div class="icp-transport">
    <button type="button" data-back aria-label="Previous frame">\u2039</button>
    <button type="button" data-play>Play</button>
    <button type="button" data-forward aria-label="Next frame">\u203A</button>
    <label>Frame <input data-frame type="range" min="0" max="0" step="1" value="0"></label>
    <output data-timing></output>
  </div>
</div>`;function Av(e,{preview:t,frame:r=0,zoom:a=4}={}){if(!e?.ownerDocument||typeof t?.inspect!="function")throw new TypeError("A host and sprite cel preview are required");let i=e.ownerDocument.defaultView;if(![1,2,3,4,6,8].includes(a))throw new RangeError("Unsupported sprite preview zoom");e.innerHTML=wy;let n=S=>e.querySelector("[data-"+S+"]"),s=n("onion"),o=n("native"),l=n("frame"),f=n("previous"),c=n("next"),d=n("difference"),u=n("neighbors"),m=n("zoom"),g=n("play"),p=n("pixel"),v=n("back"),x=n("forward"),b=new Map([[s,s.getContext("2d")],[o,o.getContext("2d")]]),y=new i.AbortController,_=(S,I,D)=>S.addEventListener(I,D,{signal:y.signal}),A,w,k,T,R;m.value=a;function h(S,I,D){let{width:L,height:P}=t;(S.width!==L||S.height!==P)&&(S.width=L,S.height=P),S.style.width=L*D+"px",S.style.height=P*D+"px",b.get(S).putImageData(new i.ImageData(new Uint8ClampedArray(I),L,P),0,0)}function E(){if(!R){p.value="Point at a pixel to inspect it.";return}let[S,I]=R,D=(I*t.width+S)*4;function L(j){return j?.[D+3]?"#"+[...j.subarray(D,D+3)].map(U=>U.toString(16).padStart(2,"0")).join("")+(j[D+3]<255?" \u03B1"+j[D+3]:""):"clear"}let P=[S+", "+I,"current "+L(A.rgba)];A.previous&&P.push("previous "+L(A.previous.rgba)),A.next&&P.push("next "+L(A.next.rgba)),p.value=P.join("  \xB7  ")}function F(){A=t.inspect(r,{previous:f.checked,next:c.checked,neighbors:u.value,changesOnly:d.checked}),h(s,A.onion,+m.value),h(o,A.rgba,1),l.max=t.count-1,l.value=r,v.disabled=r===0,x.disabled=r===t.count-1,n("timing").value=r+1+" / "+t.count+" \xB7 "+A.time.toFixed(3)+" s",l.setAttribute("aria-valuetext","Frame "+(r+1)+" of "+t.count),n("size").textContent=t.width+" \xD7 "+t.height,n("overlay-size").textContent=m.value+"\xD7 art pixels",n("before-frame").textContent=A.previous?"Frame "+(A.previous.index+1):"\u2014",n("after-frame").textContent=A.next?"Frame "+(A.next.index+1):"\u2014",E()}function B(){w!==void 0&&i.cancelAnimationFrame(w),w=void 0,g.textContent="Play"}function z(S){if(!Number.isFinite(S))throw new RangeError("Expected a finite frame index");B(),r=Math.min(t.count-1,Math.max(0,Math.round(S))),F()}function M(S){k??(k=S);let I=(T+Math.floor((S-k)*t.fps/1e3))%t.count;I!==r&&(r=I,F()),w=i.requestAnimationFrame(M)}_(g,"click",()=>{if(w!==void 0){B();return}k=void 0,T=r,g.textContent="Pause",w=i.requestAnimationFrame(M)}),_(l,"input",()=>z(+l.value)),_(v,"click",()=>z(r-1)),_(x,"click",()=>z(r+1));for(let S of[f,c,d,u,m])_(S,"change",F);return _(s,"pointermove",S=>{let I=s.getBoundingClientRect(),D=Math.floor((S.clientX-I.left)*t.width/I.width),L=Math.floor((S.clientY-I.top)*t.height/I.height);R=D>=0&&L>=0&&D<t.width&&L<t.height?[D,L]:void 0,E()}),_(s,"pointerleave",()=>{R=void 0,E()}),z(r),Object.freeze({seek:z,pause:B,setPreview(S,I=0){if(typeof S?.inspect!="function")throw new TypeError("Expected a sprite cel preview");t=S,R=void 0,z(I)},dispose(){B(),y.abort(),e.replaceChildren()}})}var ky=`
  :host{display:block;color:var(--ink-compare-text,#edf2f7);background:var(--ink-compare-background,#111925);
    font:var(--ink-compare-font,14px system-ui,sans-serif);color-scheme:dark}
  *{box-sizing:border-box}
  .shell{max-width:1500px;margin:auto;padding:28px 32px 32px}
  h1{margin:0 0 16px;font-size:clamp(24px,4vw,40px);line-height:1.05;letter-spacing:-.045em}
  :is(nav,footer){display:flex;align-items:center;gap:10px;flex-wrap:wrap}
  nav{padding:10px;margin-bottom:12px;background:var(--ink-compare-control,#1c2a3b);border-radius:6px}
  :is(button,select){color:inherit;background:var(--ink-compare-background,#111925);font:inherit;min-height:30px;
    padding:0 9px;border:1px solid var(--ink-compare-border,#52657e);border-radius:4px}
  :is(input,button,select){accent-color:var(--ink-compare-accent,#ffc27e)}
  label.time{display:flex;align-items:center;gap:8px;flex:1;min-width:135px}
  .time input{flex:1}
  output{min-width:66px;text-align:right;font-variant-numeric:tabular-nums}
  .stage{position:relative;isolation:isolate;overflow:hidden;border:1px solid var(--ink-compare-border,#52657e);border-radius:7px}
  canvas{display:block;width:100%;height:var(--ink-compare-height,440px)}
  canvas[data-orbit]{cursor:grab;touch-action:none}
  canvas:focus-visible{outline:3px solid var(--ink-compare-accent,#ffc27e);outline-offset:-3px}
  .source{position:absolute;inset-block-start:11px;padding:5px 8px;border-radius:3px;pointer-events:none;
    color:var(--ink-compare-source-text,#f6f9ff);background:var(--ink-compare-source,#172232e8)}
  .left{inset-inline-start:11px}.right{inset-inline-end:11px}
  .stage[data-mode=side-by-side] .right{inset-inline-start:calc(50% + 11px);inset-inline-end:auto}
  .divider{position:absolute;touch-action:none;z-index:1;color:var(--ink-compare-divider,#fff)}
  .stage[data-axis=x] .divider{top:0;bottom:0;width:24px;transform:translateX(-50%);cursor:ew-resize}
  .stage[data-axis=y] .divider{left:0;right:0;height:24px;transform:translateY(-50%);cursor:ns-resize}
  .divider::before,.divider::after{content:"";position:absolute;background:currentColor}
  .divider::before{top:0;bottom:0;left:calc(50% - 1px);width:2px}
  .stage[data-axis=y] .divider::before{left:0;right:0;top:calc(50% - 1px);height:2px;width:auto}
  .divider::after{width:18px;height:18px;border-radius:50%;left:50%;top:50%;transform:translate(-50%,-50%);
    border:5px double var(--ink-compare-background,#111925)}
  .divider:focus-visible{outline:3px solid var(--ink-compare-accent,#ffc27e);outline-offset:-3px}
  footer{justify-content:center;padding-top:11px;color:var(--ink-compare-muted,#afc0d3);font-size:12px}
  footer i{display:inline-block;width:11px;height:11px;margin-right:4px;vertical-align:-1px;border-radius:2px}
  [hidden]{display:none!important}
  @media(max-width:640px){.shell{padding:16px 12px}canvas{height:var(--ink-compare-height,340px)}}
`,Rv=new WeakMap,Ty={title:"Comparison",left:"Reference",right:"Comparison",play:"Play",pause:"Pause",time:"Time",mode:"View",axis:"Swipe axis",side:"Side by side",swipe:"Swipe",difference:"Signed difference",x:"Horizontal",y:"Vertical",negative:"Decrease",positive:"Increase",divider:"Swipe divider"},Nc=(e,t,r)=>Math.min(r,Math.max(t,e)),Pv=["mouse:Left","pen:Tip","touch:Contact"],Sv=(e,t)=>({input:e,scale:t}),Ey={camera:{orbit:Pv,yaw:[Sv("key:ArrowLeft",-1),"key:ArrowRight",{input:"pad:RightX",deadZone:.2}],pitch:["key:ArrowUp",Sv("key:ArrowDown",-1),{input:"pad:RightY",deadZone:.2,scale:-1}]}},Fv=e=>e.map(t=>({input:t,modifiers:["Shift"]})),zv=["key:ArrowLeft","key:ArrowUp"],Mv=["key:ArrowRight","key:ArrowDown"],Ay={divider:{drag:Pv,previous:[...zv,"pad:DPadLeft","pad:DPadUp"],next:[...Mv,"pad:DPadRight","pad:DPadDown"],"previous-fast":Fv(zv),"next-fast":Fv(Mv),start:["key:Home"],end:["key:End"]}};function Cv(e,{toolkit:t,session:r,left:a,right:i,labels:n={},controls:s={},stylesheet:o="",defaultStyles:l=!0,input:f={}}={}){let c=t?.KIT?.comparison;if(!c||!r?.subscribe||!a?.world||!i?.world||typeof o!="string"||typeof l!="boolean")throw new TypeError("Comparison view needs a toolkit, session, two worlds and valid stylesheet options");let d={...Ty,...n},u=e.ownerDocument,m=u.defaultView,g=Rv.get(e)??e.attachShadow({mode:"open"});if(g.childElementCount)throw new Error("This host already has a mounted comparison");Rv.set(e,g),g.innerHTML=`<div class="shell" part="shell">
    <h1 part="title" data-label="title"></h1>
    <nav part="toolbar">
      <button type="button" data-control="play" part="playback"></button>
      <label class="time" data-control="time" part="timeline">
        <span data-label="time"></span><input type="range" step="any" part="scrubber">
        <output part="time-value"></output></label>
      <label data-control="mode" part="mode-control"><span data-label="mode"></span>
        <select part="mode"><option value="side-by-side" data-label="side"></option>
          <option value="swipe" data-label="swipe"></option><option value="difference" data-label="difference"></option></select></label>
      <label data-control="axis" part="axis-control"><span data-label="axis"></span>
        <select part="axis"><option value="x" data-label="x"></option><option value="y" data-label="y"></option></select></label>
    </nav>
    <div class="stage" part="stage">
      <canvas part="canvas"></canvas><span class="source left" data-label="left" part="source left-label"></span>
      <span class="source right" data-label="right" part="source right-label"></span>
      <div class="divider" part="divider" role="slider" tabindex="0" aria-valuemin="0" aria-valuemax="100"></div>
    </div>
    <footer part="legend"><span><i part="negative-swatch"></i><span data-label="negative"></span></span>
      <span><i part="positive-swatch"></i><span data-label="positive"></span></span></footer>
  </div>`;function p(G,J){let X=u.createElement("style");X.textContent=G,J?g.prepend(X):g.append(X)}l&&p(ky,!0),o&&p(o,!1);let v=G=>g.querySelector(G),x=G=>v('[part="'+G+'"]');for(let G of g.querySelectorAll("[data-label]"))G.textContent=d[G.dataset.label];let b=x("stage"),y=x("canvas"),_=x("divider"),A=x("toolbar"),w=x("playback"),k=x("scrubber"),T=x("mode"),R=x("axis"),h=x("legend");x("title").hidden=!d.title,_.setAttribute("aria-label",d.divider),y.setAttribute("aria-label",d.left+" / "+d.right),s.camera!==!1&&(y.dataset.orbit="");let E;try{E=jc(y,{toolkit:t})}catch(G){throw g.replaceChildren(),G}let F,B,z=0,M=!1,S=!1,I,D,L,P,j,U=!0;function O(){!z&&!M&&!S&&(z=m.requestAnimationFrame(Y))}function q(){U=!0,O()}function W(G){if(M||S)return;let{time:J,range:X,playing:re,mode:V,axis:Z,divider:H,difference:Q}=G;b.dataset.mode=V,b.dataset.axis=Z,_.hidden=V!=="swipe"||s.divider===!1,_.style.left=Z==="x"?100*H+"%":"",_.style.top=Z==="y"?100*H+"%":"",_.setAttribute("aria-valuenow",String(Math.round(H*100))),_.setAttribute("aria-orientation",Z==="x"?"horizontal":"vertical"),T.value=V,R.value=Z,k.min=X[0],k.max=X[1],k.value=J,x("time-value").textContent=J.toFixed(2)+" s",w.textContent=re?d.pause:d.play,A.hidden=!0;for(let Te of A.querySelectorAll("[data-control]"))Te.hidden=s[Te.dataset.control]===!1||Te.dataset.control==="axis"&&V!=="swipe",Te.hidden||(A.hidden=!1);v(".left").hidden=s.sourceLabels===!1||V==="difference",v(".right").hidden=v(".left").hidden,h.hidden=s.legend===!1||V!=="difference",x("negative-swatch").style.backgroundColor=Q.negative,x("positive-swatch").style.backgroundColor=Q.positive;let Se=Math.max(V==="side-by-side"?2:1,y.clientWidth),ge=Math.max(1,y.clientHeight),xe={width:Se,height:ge},ye=c.dimensions(Se,ge,V);(!F||F.width!==ye.width||F.height!==ye.height||F.time!==J||F.camera!==G.camera||F.cameraSource!==G.cameraSource)&&(B=E.capture({left:a,right:i},G,xe),F={...ye,time:J,camera:G.camera,cameraSource:G.cameraSource}),E.present(G,xe)}function Y(G){if(z=0,M||S)return;let J=P?.poll(),X=j?.poll(),re=J?.focused||X?.focused,V=D===void 0?0:Nc((G-D)/1e3,0,.05);D=re?G:void 0,J?.focused&&B&&V&&(J.values.yaw||J.values.pitch)&&ae(B.yaw+(J.values.yaw??0)*V*1.8,B.pitch+(J.values.pitch??0)*V*1.8);let Z=r.snapshot();Z.playing&&I!==void 0&&(Z=r.advance(Math.max(0,G-I)/1e3)),I=Z.playing?G:void 0,(U||Z.playing)&&(U=!1,W(Z)),(Z.playing||re)&&O()}w.onclick=()=>r.snapshot().playing?r.pause():r.play(),T.onchange=()=>r.update({mode:T.value}),R.onchange=()=>r.update({axis:R.value}),k.oninput=()=>r.seek(Number(k.value));function K(G){let J=b.getBoundingClientRect(),re=r.snapshot().axis==="x"?(G.clientX-J.left)/J.width:(G.clientY-J.top)/J.height;r.update({divider:Nc(re,0,1)})}function ae(G,J){r.update({camera:{...r.snapshot().camera,yaw:G,pitch:Nc(J,-1.55,1.55),pose:null}})}function te(G,J,X,re,V){return wn(G,{contexts:J,...X,toolkit:t,onFocus(Z){q(),X?.onFocus?.(Z)},onAction(Z){re?.(Z),X?.onAction?.(Z)},onPointer(Z){V?.(Z),X?.onPointer?.(Z)}})}try{f!==!1&&f?.divider!==!1&&s.divider!==!1?j=te(_,Ay,f?.divider,G=>{if(_.hidden||!["press","repeat"].includes(G.phase))return;let{divider:J}=r.snapshot(),X={start:0,end:1,previous:J-.01,next:J+.01,"previous-fast":J-.1,"next-fast":J+.1}[G.action];Number.isFinite(X)&&r.update({divider:Nc(X,0,1)})},G=>{!_.hidden&&G.action==="drag"&&G.phase!=="cancel"&&K(G.event)}):_.tabIndex=-1,f!==!1&&f?.canvas!==!1&&s.camera!==!1&&(P=te(y,Ey,f?.canvas,void 0,G=>{G.action==="orbit"&&(G.phase==="start"&&B&&!L&&(L={id:G.id,point:G.point,yaw:B.yaw,pitch:B.pitch}),L?.id===G.id&&(G.phase==="move"?ae(L.yaw-(G.point[0]-L.point[0])*.008,L.pitch+(G.point[1]-L.point[1])*.008):(G.phase==="end"||G.phase==="cancel")&&(L=void 0)))}))}catch(G){throw j?.dispose(),P?.dispose(),E.dispose(),g.replaceChildren(),m.cancelAnimationFrame(z),G}let pe=()=>{S=!0,I=D=void 0,F=void 0,m.cancelAnimationFrame(z),z=0},oe=()=>{S=!1,q()};y.addEventListener("webglcontextlost",pe),y.addEventListener("webglcontextrestored",oe);let $=new m.ResizeObserver(q);$.observe(y);let ne=r.subscribe(q);return Object.freeze({input:Object.freeze({canvas:P,divider:j}),render(){m.cancelAnimationFrame(z),z=0,F=void 0;let G=r.snapshot();W(G),(G.playing||P?.focused||j?.focused)&&O()},destroy(){M||(M=!0,ne(),$.disconnect(),P?.dispose(),j?.dispose(),m.cancelAnimationFrame(z),y.removeEventListener("webglcontextlost",pe),y.removeEventListener("webglcontextrestored",oe),E.dispose(),g.replaceChildren())}})}var Dv=new WeakMap,Ry={title:"Checkpoint branches",play:"Play",pause:"Pause",step:"Step",branch:"Active branch",tick:"Tick",playing:"Playing",paused:"Paused",mark:"Pin checkpoint",markName:"Checkpoint ID",fork:"Fork branch",forkName:"Branch ID",origin:"Starting point",current:"Active branch head",inputs:"Simulation inputs",apply:"Queue inputs",actions:"Actions"},Sy=`
  :host{display:block;color:var(--ink-branch-text,#eaf0f5);background:var(--ink-branch-background,#18232e);
    font:var(--ink-branch-font,14px system-ui,sans-serif);color-scheme:var(--ink-branch-color-scheme,dark)}
  *{box-sizing:border-box}
  [hidden]{display:none!important}
  .shell{padding:var(--ink-branch-padding,16px);display:grid;gap:12px}
  h2{margin:0;font-size:18px}
  :is(.bar,form,.actions,label){display:flex;gap:8px;align-items:center;flex-wrap:wrap}
  label{font-size:12px}
  .bar,form,.actions{display:flex;gap:10px;align-items:end;border:1px solid var(--ink-branch-border,#4e6172);
    border-radius:7px;padding:9px;background:var(--ink-branch-panel,#202e3b)}
  :is(button,input,select){font:inherit;color:inherit;background:var(--ink-branch-background,#18232e);
    border:1px solid var(--ink-branch-border,#4e6172);border-radius:4px;min-height:32px;padding:4px 8px}
  :is(button,input,select):focus-visible{outline:2px solid var(--ink-branch-accent,#e9b77b);outline-offset:2px}
  button{cursor:pointer}input[type=number]{width:88px}input[required]{max-width:160px}
  label span{white-space:nowrap}output{margin-inline-start:auto;font-variant-numeric:tabular-nums}
  [role=alert]{margin:0;color:var(--ink-branch-error,#ffbcab)}
`;function Iv(e,{session:t,inputs:r=[],actions:a=[],labels:i={},controls:n={},clock:s=!0,stylesheet:o="",defaultStyles:l=!0}={}){if(!t?.subscribe||!t?.checkpoint||!Array.isArray(r)||!Array.isArray(a)||typeof s!="boolean"||typeof l!="boolean"||typeof o!="string")throw new TypeError("Branch controls need a branch session and valid mount settings");let f=t.checkpoint().manual,c=r.map(j=>{if(!j||!Object.hasOwn(f,j.port))throw new Error("Unknown mounted input "+j?.port);let U=f[j.port];return{spec:j,type:typeof U}});if(a.some(j=>!j||typeof j.action!="string"))throw new TypeError("Invalid mounted simulation action");let d={...Ry,...i},u=e.ownerDocument,m=u.defaultView,g=Dv.get(e)??e.attachShadow({mode:"open"});if(g.childElementCount)throw new Error("This host already has mounted branch controls");if(Dv.set(e,g),g.innerHTML=`<div class="shell" part="shell">
    <h2 part="title" data-label="title"></h2>
    <div class="bar" part="transport">
      <label part="branch-control"><span data-label="branch"></span><select part="branch"></select></label>
      <button type="button" part="playback"></button><button type="button" part="step" data-label="step"></button>
      <output part="status" role="timer" aria-live="off"></output>
    </div>
    <form part="mark-controls">
      <label><span data-label="markName"></span><input name="id" part="mark-name" required maxlength="96"></label>
      <button part="mark" data-label="mark"></button>
    </form>
    <form part="fork-controls">
      <label><span data-label="origin"></span><select name="origin" part="origin"></select></label>
      <label><span data-label="forkName"></span><input name="id" part="fork-name" required maxlength="96"></label>
      <button part="fork" data-label="fork"></button>
    </form>
    <form part="input-controls" aria-label=""><button part="apply" data-label="apply"></button></form>
    <div class="actions" part="action-controls" role="group" aria-label=""></div>
    <p part="error" role="alert" hidden></p><slot></slot>
  </div>`,l||o){let j=u.createElement("style");j.textContent=(l?Sy:"")+o,g.prepend(j)}let p=j=>g.querySelector('[part="'+j+'"]');for(let j of g.querySelectorAll("[data-label]"))j.textContent=d[j.dataset.label];let v=p("playback"),x=p("step"),b=p("branch"),y=p("origin"),_=p("error"),A=p("input-controls"),w=p("action-controls"),k=p("mark-controls"),T=p("fork-controls");p("title").hidden=!d.title,p("branch-control").hidden=n.branch===!1,v.hidden=x.hidden=n.playback===!1,k.hidden=n.mark===!1,T.hidden=n.fork===!1,A.hidden=n.inputs===!1||!r.length,w.hidden=n.actions===!1||!a.length,A.setAttribute("aria-label",d.inputs),w.setAttribute("aria-label",d.actions);let R=0,h,E,F,B;function z(j){try{return j(),_.hidden=!0,_.textContent="",!0}catch(U){return _.hidden=!1,_.textContent=U.message,!1}}function M(j){t.pause(),t.queue(j)}let S=c.map(({spec:j,type:U})=>{let O=u.createElement("label"),q=u.createElement("span"),W=u.createElement("input");return q.textContent=j.label??j.port,W.setAttribute("part","input"),W.type=U==="boolean"?"checkbox":U==="number"?"number":"text",U==="number"&&(W.required=!0,W.step=j.step??"any",j.min!==void 0&&(W.min=j.min),j.max!==void 0&&(W.max=j.max)),O.append(q,W),A.insertBefore(O,p("apply")),{port:j.port,input:W,type:U}});for(let j of a){let U=u.createElement("button");U.type="button",U.textContent=j.label??j.action,U.setAttribute("part","action"),U.onclick=()=>z(()=>M({actions:[{action:j.action,args:j.args??{}}]})),w.append(U)}function I(j,U){let O=j.value;j.replaceChildren(...U.map(([q,W])=>{let Y=u.createElement("option");return Y.value=q,Y.textContent=W,Y})),U.some(([q])=>q===O)&&(j.value=O)}function D(j){if(v.textContent=j.playing?d.pause:d.play,p("status").textContent=d.tick+" "+j.tick+" \xB7 "+(j.playing?d.playing:d.paused),(!F||F!==j.branches.length)&&(I(b,j.branches.map(U=>[U.id,U.label])),F=j.branches.length),b.value=j.active,B!==j.marks.length&&(I(y,[["",d.current],...j.marks.map(U=>[U.id,U.id+" \xB7 "+d.tick.toLowerCase()+" "+U.tick])]),B=j.marks.length),S.length){let U=t.checkpoint(),O=E!==j.active;for(let q of S){let W=U.pending.findLast(K=>K.tick===j.tick+1&&K.action==="world/input"&&K.args.port===q.port),Y=W?W.args.value:U.manual[q.port];(O||g.activeElement!==q.input)&&(q.type==="boolean"?q.input.checked=Y:q.input.value=q.type==="number"?String(Y):JSON.stringify(Y))}E=j.active}j.playing&&s&&!R&&(R=m.requestAnimationFrame(L)),j.playing||(m.cancelAnimationFrame(R),R=0,h=void 0)}function L(j){if(R=0,!t.status().playing)return;let U=h;h=j,U!==void 0&&z(()=>t.update(Math.max(0,(j-U)/1e3))),t.status().playing&&!R&&(R=m.requestAnimationFrame(L))}v.onclick=()=>z(()=>t.status().playing?t.pause():t.play()),x.onclick=()=>z(()=>t.step()),b.onchange=()=>z(()=>t.select(b.value)),k.onsubmit=j=>{j.preventDefault(),z(()=>{t.pause(),t.mark(p("mark-name").value.trim())})&&k.reset()},T.onsubmit=j=>{j.preventDefault(),z(()=>t.fork(p("fork-name").value.trim(),y.value?{mark:y.value}:{}))&&(p("fork-name").value="")},A.onsubmit=j=>{j.preventDefault(),z(()=>M({inputs:Object.fromEntries(S.map(({port:U,input:O,type:q})=>[U,q==="number"?O.valueAsNumber:q==="boolean"?O.checked:JSON.parse(O.value)]))}))};let P=t.subscribe(D);return Object.freeze({destroy(){P(),m.cancelAnimationFrame(R),s&&t.pause(),g.replaceChildren()}})}function Fy({radius:e,encode:t,decode:r,crosstalk:a}){let i=(n,s)=>"vec3("+n.map(o=>"dot(vec3("+o.map(l=>l.toFixed(6)).join(",")+"), "+s+")").join(",")+")";return{uniforms:`
uniform float u_lumaWeights[${e+1}], u_chromaWeights[${e+1}], u_artifacts;
uniform vec2 u_carrier;
vec2 carrierAt(int x) {
  int phase = x & 3;
  vec2 quarter = vec2(-u_carrier.y, u_carrier.x);
  return phase == 0 ? u_carrier : phase == 1 ? quarter : phase == 2 ? -u_carrier : -quarter;
}
vec3 signalOf(vec3 rgb) { return ${i(t,"rgb")}; }`,source:`
  ivec2 pixel = ivec2(gl_FragCoord.xy), size = ivec2(u_size);
  vec4 center = texelFetch(u_from, pixel, 0);
  if (center.a == 0.0) return center;
  vec3 original = signalOf(center.rgb), low = vec3(0.0);
  float lumaWeight = 0.0, chromaWeight = 0.0;
  vec2 rainbow = vec2(0.0);
  for (int offset = -${e}; offset <= ${e}; offset++) {
    int x = clamp(pixel.x + offset, 0, size.x - 1), tap = abs(offset);
    vec4 sampleColor = texelFetch(u_from, ivec2(x, pixel.y), 0);
    vec3 signal = signalOf(sampleColor.rgb);
    float lw = u_lumaWeights[tap] * sampleColor.a, cw = u_chromaWeights[tap] * sampleColor.a;
    lumaWeight += lw;
    chromaWeight += cw;
    low += signal * vec3(lw, cw, cw);
    if (u_artifacts > 0.0) rainbow += (signal.x - original.x) * cw * carrierAt(x);
  }
  low /= vec3(lumaWeight, chromaWeight, chromaWeight);
  float artifacts = ((size.y - 1 - pixel.y) & 1) == 0 ? u_artifacts : -u_artifacts;
  low.x += ${a[0]} * artifacts * dot(original.yz - low.yz, carrierAt(pixel.x));
  low.yz += ${a[1]} * artifacts * rainbow / chromaWeight;
  return vec4(clamp(${i(r,"low")}, 0.0, 1.0), center.a);`}}function Bv(e,{toolkit:t,contextAttributes:r,...a}={}){let i=t?.KIT?.cameraAtlas;if(!i)throw new TypeError("Camera atlases need the Ink Studio toolkit");let n=i.prepare(a),s=en(e,{toolkit:t,contextAttributes:r,reuseOrder:!1}),o=e.getContext("webgl2"),{width:l,height:f}=n,c,d,u=!1;function m(){if(u)throw new Error("The camera atlas has been disposed");if(o.isContextLost())throw new Error("The camera atlas WebGL context is lost")}function g(v){let x=o.getParameter(o.READ_FRAMEBUFFER_BINDING),b=o.getParameter(o.DRAW_FRAMEBUFFER_BINDING);try{return v()}finally{o.bindFramebuffer(o.READ_FRAMEBUFFER,x),o.bindFramebuffer(o.DRAW_FRAMEBUFFER,b)}}let p=()=>d.reset();try{c=$i(o);let v=c.createTarget(l,f),x=c.createTarget(1,1),b=new Float32Array(4),y;return d=i.create(n,{clear(){m();let _=o.isEnabled(o.SCISSOR_TEST),A=o.getParameter(o.COLOR_WRITEMASK);try{g(()=>{o.bindFramebuffer(o.DRAW_FRAMEBUFFER,v.framebuffer),o.disable(o.SCISSOR_TEST),o.colorMask(!0,!0,!0,!0),o.clearBufferfv(o.COLOR,0,b)})}finally{o.colorMask(...A),_&&o.enable(o.SCISSOR_TEST)}},capture(_,A,w,k,T){m(),g(()=>{let{x:R,y:h,width:E,height:F}=w;if((x.width!==E||x.height!==F)&&x.resize(E,F),T){c.setSource("render-output",T);try{c.draw({shader:"mix",from:"render-output",to:"render-output",value:0,phase:0,progress:0,time:A.time},{target:x})}finally{c.removeSource("render-output")}}else s.render(_,{...A,target:x});let B=x.framebuffer;k&&(y||(c.registerShader("composite-video",Fy(i.video)),c.setSource("video-input",x),y=c.createTarget(E,F)),(y.width!==E||y.height!==F)&&y.resize(E,F),c.draw({shader:"composite-video",from:"video-input",to:"video-input",value:0,phase:0,progress:0,time:A.time},{target:y,uniforms:{u_lumaWeights:k.luma,u_chromaWeights:k.chroma,u_artifacts:k.artifacts,u_carrier:i.video.carrier(k,A.time)}}),B=y.framebuffer);let z=v.framebuffer;o.bindFramebuffer(o.READ_FRAMEBUFFER,B),o.bindFramebuffer(o.DRAW_FRAMEBUFFER,z),o.disable(o.SCISSOR_TEST),o.blitFramebuffer(0,0,E,F,R,f-h-F,R+E,f-h,o.COLOR_BUFFER_BIT,o.NEAREST)})},read({x:_,y:A,width:w,height:k}){m();let T=new Uint8Array(w*k*4);g(()=>{o.bindFramebuffer(o.READ_FRAMEBUFFER,v.framebuffer);let E=o.getParameter(o.PIXEL_PACK_BUFFER_BINDING),F=[o.PACK_ALIGNMENT,o.PACK_ROW_LENGTH,o.PACK_SKIP_PIXELS,o.PACK_SKIP_ROWS],B=F.map(z=>o.getParameter(z));o.bindBuffer(o.PIXEL_PACK_BUFFER,null);try{F.forEach((z,M)=>o.pixelStorei(z,M===0?4:0)),o.readPixels(_,f-A-k,w,k,o.RGBA,o.UNSIGNED_BYTE,T)}finally{F.forEach((z,M)=>o.pixelStorei(z,B[M])),o.bindBuffer(o.PIXEL_PACK_BUFFER,E)}});let R=new Uint8Array(T.length),h=w*4;for(let E=0;E<k;E++){let F=(k-1-E)*h;R.set(T.subarray(F,F+h),E*h)}return{w,h:k,rgba:R}},texture(_,A){return _!==o?null:(m(),{texture:g(()=>v.texture),region:[A.x,A.y,A.width,A.height]})},dispose(){u=!0,e.removeEventListener?.("webglcontextrestored",p),s.dispose(),c.dispose()}}),e.addEventListener?.("webglcontextrestored",p),Object.freeze({...d,get texture(){return m(),g(()=>v.texture)}})}catch(v){throw s.dispose(),c?.dispose(),v}}var Lv=new WeakMap,zy={title:"Causal inspection",selection:"Inspect",current:"Current condition",evidence:"Recorded evidence",tick:"Tick",choose:"Select an object or region",disabled:"Causal recording is disabled",unrecorded:"No retained evidence for this selection",complete:"Recorded links available",partial:"Some ancestors are unavailable",parents:"Recorded links",state:"State",event:"Event",command:"Action",reading:"Reading",decision:"Decision",input:"Input",output:"Output",transfer:"Transfer"},My=`
  :host{display:block;background:var(--ink-cause-background,#17232b);color:var(--ink-cause-text,#eff2f4);
    font:var(--ink-cause-font,14px system-ui,sans-serif);color-scheme:var(--ink-cause-color-scheme,dark)}
  *{box-sizing:border-box}
  [hidden]{display:none!important}
  .shell{padding:var(--ink-cause-padding,14px);display:grid;gap:14px;
    grid-template-columns:minmax(0,1fr) minmax(280px,var(--ink-cause-width,390px))}
  .preview{min-width:0}.panel{min-width:0;display:grid;gap:12px;align-content:start}
  h2,h3,p,dl,ol{margin:0}h2{font-size:18px}h3{font-size:14px}
  header{display:flex;gap:12px;justify-content:space-between;align-items:center;flex-wrap:wrap}
  select,button{font:inherit;color:inherit;background:var(--ink-cause-background,#17232b);
    border:1px solid var(--ink-cause-border,#52646e);border-radius:4px;padding:4px 7px}
  :is(select,button,summary):focus-visible{outline:2px solid var(--ink-cause-accent,#9bd6c1);outline-offset:2px}
  label{display:flex;gap:7px;align-items:center}button,summary{cursor:pointer}summary strong{font-weight:650}
  .muted{color:var(--ink-cause-muted,#b3c2ca);font-size:12px}
  dl{display:grid;gap:6px;margin-top:6px}dl div{display:flex;gap:8px;justify-content:space-between}
  dd{margin:0;overflow-wrap:anywhere;text-align:end}
  ol{list-style:none;padding:0;display:grid;gap:6px;margin-top:7px;max-height:var(--ink-cause-height,430px);overflow:auto}
  li{border:1px solid var(--ink-cause-border,#52646e);border-radius:5px;padding:7px 9px;overflow-wrap:anywhere}
  li[data-root=true]{border-inline-start:3px solid var(--ink-cause-accent,#9bd6c1)}
  summary>span{float:inline-end;margin-inline-start:6px}
  li p{margin-top:6px}li button{font-size:12px;margin:5px 5px 0 0}
  @media(max-width:710px){.shell{grid-template-columns:minmax(0,1fr)}}
`,kf=e=>String(e).replaceAll("-"," ");function ri(e){let t=typeof e=="string"?e:JSON.stringify(e);return t?.length>150?t.slice(0,147)+"\u2026":t??""}function Ov({kind:e,sample:t}){if(t.status!=="ok")return t.reason??t.status;let r=e==="account"?t.value.balance:t.value,a=e==="account"?t.value.units:t.provenance?.units;return ri(r)+(a?" "+a:"")}function Py(e){let{data:t,kind:r,type:a}=e;return a==="state"&&r==="account-balance"?t.account+" \xB7 "+ri(t.previous)+" \u2192 "+ri(t.balance)+" "+t.units:a==="state"&&r==="balance-before-transfer"?t.account+" \xB7 "+ri(t.balance)+" "+t.units:r==="transfer"&&typeof t.from=="string"&&typeof t.to=="string"?t.from+" \u2192 "+t.to+" \xB7 "+ri(t.applied)+" "+t.units+" \xB7 "+t.status:a==="command"?t.action+(t.commandId?" \xB7 "+t.commandId:""):a==="reading"?t.field+" \xB7 "+Ov({sample:t.result}):e.port?e.port+" \xB7 "+ri(t.value):e.system+" \xB7 "+ri(t)}function jv(e,{query:t,targets:r=[],selection:a,options:i={},labels:n={},controls:s={},stylesheet:o="",defaultStyles:l=!0,formatCondition:f=Ov,formatEvidence:c=Py}={}){if(typeof t!="function"&&typeof t?.trace!="function"||!Array.isArray(r)||typeof o!="string"||typeof l!="boolean"||typeof f!="function"||typeof c!="function")throw new TypeError("Invalid causal inspection view settings");let d=new Map;for(let k of r){if(!k||typeof k.id!="string"||!k.id||!k.at||d.has(k.id))throw new TypeError("Causal inspection targets need distinct IDs and selectors");d.set(k.id,k)}let u=e.ownerDocument,m={...zy,...n},g=Lv.get(e)??e.attachShadow({mode:"open"});if(g.childElementCount)throw new Error("This host already has a causal inspection");if(Lv.set(e,g),g.innerHTML=`<div class="shell" part="shell">
    <div class="preview" part="preview"><slot></slot></div>
    <aside class="panel" part="panel">
      <header><h2 part="title"></h2><label part="selection-control"><span></span><select part="selection"></select></label></header>
      <div class="muted" part="coverage" role="status"></div>
      <section part="current"><h3></h3><dl part="conditions"></dl></section>
      <section part="evidence"><h3></h3><ol part="nodes"></ol></section>
    </aside></div>`,l||o){let k=u.createElement("style");k.textContent=(l?My:"")+o,g.prepend(k)}let p=k=>g.querySelector('[part="'+k+'"]'),v=p("selection");p("title").textContent=m.title,p("title").hidden=!m.title,p("selection-control").hidden=s.selection===!1||!r.length,p("selection-control").querySelector("span").textContent=m.selection,p("current").querySelector("h3").textContent=m.current,p("evidence").querySelector("h3").textContent=m.evidence;for(let[k,T]of[["",m.choose],...r.map(R=>[R.id,R.label??R.id])]){let R=u.createElement("option");R.value=k,R.textContent=T,v.append(R)}let x=a??r[0]?.id,b,y=!1;function _(k){let T=p("nodes"),R=p("conditions"),h=p("coverage");if(T.replaceChildren(),R.replaceChildren(),p("current").hidden=s.current===!1||!k?.conditions.length,p("evidence").hidden=s.evidence===!1||!k?.nodes.length,h.textContent=k?m.tick+" "+k.tick+" \xB7 "+(m[k.status]??k.status)+(k.gaps.length?" ("+k.gaps.length+")":""):m.choose,!k)return;for(let S of k.conditions){let I=u.createElement("div"),D=u.createElement("dt"),L=u.createElement("dd");D.textContent=S.name,L.textContent=f(S),I.append(D,L),R.append(I)}let E=new Map,F=new Map,B=new Map(k.roots.map(S=>[S.id,S.match])),z=new Map(k.nodes.map(S=>[S.id,S])),M=new Map(k.gaps.map(S=>[S.id,S.reason]));for(let{effect:S,cause:I}of k.edges)F.has(S)||F.set(S,[]),F.get(S).push(I);for(let S of k.nodes){let I=u.createElement("li"),D=u.createElement("details"),L=u.createElement("summary"),P=u.createElement("strong"),j=u.createElement("span"),U=u.createElement("p");if(I.setAttribute("part","node"),I.dataset.root=String(B.has(S.id)),I.dataset.type=S.kind==="transfer"?"transfer":S.type,P.textContent=kf(S.kind),j.className="muted",j.textContent=(m[I.dataset.type]??I.dataset.type)+" \xB7 "+m.tick+" "+S.tick,L.append(P,j),U.textContent=c(S),D.append(L,U),S.basis){let q=u.createElement("p");q.className="muted",q.setAttribute("part","basis"),q.textContent=m[S.basis]??kf(S.basis),D.append(q)}D.open=B.has(S.id);let O=F.get(S.id)??[];if(O.length){let q=u.createElement("p");q.className="muted",q.textContent=m.parents,D.append(q);for(let W of O){let Y=u.createElement("button");Y.type="button";let K=z.get(W);Y.textContent=K?kf(K.kind)+" \xB7 "+m.tick+" "+K.tick:W,Y.title=K?W:M.get(W)??W,Y.onclick=()=>{let ae=E.get(W);ae.open=!0,ae.querySelector("summary").focus()},Y.disabled=!K,D.append(Y)}}E.set(S.id,D),I.append(D),T.append(I)}}function A(){if(y)return b;let k=typeof x=="string"?d.get(x):null,T=k?.at??x;return v.value=k?.id??"",b=T?(typeof t=="function"?t():t).trace("world/causal-inspection",T,{...i,...k?.options}).value:null,_(b),b}function w(k){if(typeof k=="string"&&!d.has(k))throw new Error("Unknown causal inspection target "+k);return x=k,A()}v.onchange=()=>w(v.value||null);try{A()}catch(k){throw g.replaceChildren(),k}return Object.freeze({select:w,refresh:A,report:()=>b,destroy(){y=!0,g.replaceChildren()}})}async function Nv(e){let t=Object.create(null);for(let r of e){let{default:a}=await import(r);if(!a||typeof a!="object"||Array.isArray(a))throw Error("A simulation worker module must default-export a system factory table");for(let[i,n]of Object.entries(a)){if(!/^[A-Za-z0-9_][A-Za-z0-9_.-]{0,95}$/.test(i)||["__proto__","constructor","prototype"].includes(i)||typeof n!="function"||Object.hasOwn(t,i))throw Error("Invalid or duplicate simulation worker factory "+i);t[i]=n}}return Object.freeze(t)}var Cy={};async function Gv(e,{bundle:t,modules:r=[],timeoutMs:a=3e4}={}){if(!Number.isInteger(e)||e<1||e>32)throw Error("Worker count must be 1\u201332");if(!Number.isInteger(a)||a<1||a>6e4)throw Error("Simulation worker timeout must be 1\u201360000 ms");if(typeof Worker!="function")throw Error("Browser simulation workers need the Worker API");let i=v=>v instanceof URL||typeof v=="string"&&v.length>0;if(!i(t)||!Array.isArray(r)||!r.every(i))throw Error("Browser simulation workers need an explicit module bundle and module URLs");let n=v=>new URL(v,globalThis.location.href).href,s=n(t),o=r.map(n),l=await Nv(o),f=[],c=!1,d=Promise.resolve();function u(v){if(!c){c=!0;for(let x of f)x.close(v);f.length=0}}function m(){let v=new Worker(new URL("./simulation-worker.mjs",Cy.url),{type:"module"}),x,b;return v.addEventListener("message",({data:y})=>x?.(null,y)),v.addEventListener("error",y=>u(Error(y.message||"Simulation worker failed to load"))),v.addEventListener("messageerror",()=>u(Error("Invalid simulation worker message"))),{send(y,_){return c?Promise.reject(Error("Simulation worker pool is closed")):new Promise((A,w)=>{let k=setTimeout(()=>u(Error("Simulation worker timed out")),a);x=(T,R)=>{x=void 0,clearTimeout(k),T?w(T):A(R)};try{v.postMessage({...!b&&{bundle:s,modules:o},...b!==y&&{world:y},jobs:_}),b=y}catch(T){u(T)}})},close(y){x?.(y),v.terminate()}}}async function g(v,x){if(c)throw Error("Simulation worker pool is closed");let b=Math.min(x.length,e),y=Array.from({length:b},()=>[]);for(let _=0;_<x.length;_++)y[_%b].push(x[_]);try{let _=y.map((k,T)=>f[T]??(f[T]=m())),A=await Promise.all(_.map((k,T)=>k.send(v,y[T]))),w=new Map;for(let[k,T]of A.entries()){if(T?.error)throw Error(T.error.message,{cause:T.error});if(!Array.isArray(T?.results)||T.results.length!==y[k].length)throw Error("Invalid simulation worker reply");for(let[R,[h,E]]of T.results.entries()){if(h!==y[k][R].name||!E)throw Error("Invalid simulation worker job result");w.set(h,E)}}return{workers:b,results:w}}catch(_){throw u(_),_}}function p(v,x){let b=d.then(()=>g(v,x));return d=b.catch(()=>{}),b}return Object.freeze({size:e,async:!0,implementations:l,solve:p,close:()=>u(Error("Simulation worker pool is closed"))})}var Ef=new Map([["rgba8unorm",4],["rgba16float",8],["rgba32float",16],["r32float",4]]),Dy=new Map([["read-buffer","buffer"],["write-buffer","buffer"],["uniform","buffer"],["read-texture","texture"],["write-texture","texture"]]),Tf=new Set(["write-buffer","write-texture"]),Iy=(e,t)=>Math.ceil(e/t)*t,Gc=e=>Number.isSafeInteger(e)&&e>0,Uv=e=>e&&typeof e=="object"&&!Array.isArray(e),qv=e=>{if(e instanceof ArrayBuffer)return new Uint8Array(e);if(ArrayBuffer.isView(e))return new Uint8Array(e.buffer,e.byteOffset,e.byteLength);throw new TypeError("GPU data must be an ArrayBuffer or a typed array")};function Wv(e){if(!Uv(e?.resources)||!Array.isArray(e.nodes))throw new TypeError("Expected GPU graph resources and nodes");let t=new Map(Object.entries(e.resources).map(([f,c])=>{if(!f||!Uv(c))throw new TypeError("Invalid GPU resource: "+f);if(c.type==="buffer"&&Gc(c.size)&&c.size%4===0)return[f,{type:c.type,size:c.size}];if(c.type==="texture"&&Gc(c.width)&&Gc(c.height)&&Ef.has(c.format))return[f,{type:c.type,width:c.width,height:c.height,format:c.format}];throw new TypeError("Invalid GPU resource dimensions or format: "+f)})),r=new Map,a=new Map;for(let f of e.nodes){let{id:c,shader:d,bindings:u,workgroups:m,entryPoint:g="main"}=f??{};if(typeof c!="string"||!c||r.has(c)||typeof d!="string"||!d.trim()||typeof g!="string"||!g||!Array.isArray(u)||!Array.isArray(m)||m.length<1||m.length>3||!m.every(Gc))throw new TypeError("Invalid GPU graph node: "+c);let p=new Set,v=u.map(x=>{let{resource:b,mode:y}=x??{};if(!t.has(b)||t.get(b).type!==Dy.get(y)||p.has(b))throw new TypeError("Invalid GPU binding in "+c+": "+b);if(p.add(b),Tf.has(y)){if(a.has(b))throw new Error("GPU resource has multiple writers: "+b);a.set(b,c)}return{resource:b,mode:y}});if(!v.some(x=>Tf.has(x.mode)))throw new Error("GPU node requires an output: "+c);r.set(c,{id:c,shader:d,entryPoint:g,bindings:v,workgroups:[...m]})}let i=new Set,n=new Set,s=[],o=new Map;for(let f of r.values())o.set(f.id,f.bindings.filter(c=>!Tf.has(c.mode)&&a.has(c.resource)).map(c=>a.get(c.resource)));function l(f){if(!n.has(f)){if(i.has(f))throw new Error("Cycle in GPU graph at "+f);i.add(f);for(let c of o.get(f))l(c);i.delete(f),n.add(f),s.push(r.get(f))}}for(let f of r.keys())l(f);return{resources:t,writers:a,order:s,dependencies:o}}function Rf(e){let{order:t,writers:r}=Wv(e);return{order:t.map(a=>a.id),outputs:Object.fromEntries(r)}}function By(e,t,r){let a=GPUShaderStage.COMPUTE;switch(t){case"read-texture":return{binding:r,visibility:a,texture:{sampleType:"unfilterable-float"}};case"write-texture":return{binding:r,visibility:a,storageTexture:{access:"write-only",format:e.format}};case"uniform":return{binding:r,visibility:a,buffer:{type:"uniform"}};default:return{binding:r,visibility:a,buffer:{type:t==="read-buffer"?"read-only-storage":"storage"}}}}function Ly(e,t,r){let{maxBufferSize:a,maxTextureDimension2D:i}=e.limits;if(r.type==="buffer"){if(r.size>a)throw new RangeError("GPU buffer exceeds device limit: "+t);let s=GPUBufferUsage.COPY_SRC|GPUBufferUsage.COPY_DST|GPUBufferUsage.UNIFORM|GPUBufferUsage.STORAGE|GPUBufferUsage.VERTEX|GPUBufferUsage.INDEX|GPUBufferUsage.INDIRECT;return e.createBuffer({label:t,size:r.size,usage:s})}if(Math.max(r.width,r.height)>i)throw new RangeError("GPU texture exceeds device limit: "+t);let n=GPUTextureUsage.COPY_SRC|GPUTextureUsage.COPY_DST|GPUTextureUsage.TEXTURE_BINDING|GPUTextureUsage.STORAGE_BINDING;return e.createTexture({label:t,size:[r.width,r.height],format:r.format,usage:n})}async function Af(e,t){e.pushErrorScope("validation");let r;try{r=t()}finally{let a=await e.popErrorScope();if(a)throw new Error("WebGPU graph validation: "+a.message)}return r}async function Oy(e,t,r,a){if(t.workgroups.some(u=>u>e.limits.maxComputeWorkgroupsPerDimension))throw new RangeError("GPU dispatch exceeds device limit: "+t.id);let i=e.createShaderModule({label:t.id,code:t.shader}),s=(await i.getCompilationInfo()).messages.filter(u=>u.type==="error");if(s.length)throw new Error("WGSL "+t.id+": "+s.map(u=>`${u.lineNum}:${u.linePos} ${u.message}`).join(`
`));let o=t.bindings.map(({resource:u,mode:m},g)=>By(r.get(u),m,g)),{groupLayout:l,layout:f}=await Af(e,()=>{let u=e.createBindGroupLayout({label:t.id,entries:o});return{groupLayout:u,layout:e.createPipelineLayout({bindGroupLayouts:[u]})}}),c=await e.createComputePipelineAsync({label:t.id,layout:f,compute:{module:i,entryPoint:t.entryPoint}}),d=await Af(e,()=>e.createBindGroup({label:t.id,layout:l,entries:t.bindings.map(({resource:u},m)=>({binding:m,resource:r.get(u).type==="buffer"?{buffer:a.get(u)}:a.get(u).createView()}))}));return{pipeline:c,bindGroup:d}}async function Uc(e,t){let{resources:r,writers:a,order:i,dependencies:n}=Wv(t);if(!e?.createComputePipelineAsync||!e.pushErrorScope||!globalThis.GPUBufferUsage)throw new TypeError("A WebGPU device is required");let s=new Map,o=new Map,l=!1;function f(){if(!l){l=!0;for(let m of s.values())m.destroy();s.clear(),o.clear()}}try{await Af(e,()=>{for(let[m,g]of r)s.set(m,Ly(e,m,g))});for(let m of i)o.set(m.id,await Oy(e,m,r,s))}catch(m){throw f(),m}function c(m,g){if(l)throw new Error("GPU graph is disposed");let p=r.get(m);if(!p||g&&p.type!==g)throw new TypeError("Unknown or incompatible GPU resource: "+m);return p}function d(m,g){if(l)throw new Error("GPU graph is disposed");let p;if(g!==void 0){let x=function(b){if(!(b===void 0||p.has(b))){p.add(b);for(let y of n.get(b))x(y)}};var v=x;if(!Array.isArray(g))throw new TypeError("Expected an array of GPU output resource names");p=new Set;for(let b of g)c(b),x(a.get(b))}for(let x of i){if(p&&!p.has(x.id))continue;let{pipeline:b,bindGroup:y}=o.get(x.id),_=m.beginComputePass({label:x.id});_.setPipeline(b),_.setBindGroup(0,y),_.dispatchWorkgroups(...x.workgroups),_.end()}}async function u(m,g){if(m>e.limits.maxBufferSize)throw new RangeError("GPU readback size exceeds device limit");let p=e.createBuffer({size:m,usage:GPUBufferUsage.COPY_DST|GPUBufferUsage.MAP_READ});try{let v=e.createCommandEncoder();return g(v,p),e.queue.submit([v.finish()]),await p.mapAsync(GPUMapMode.READ),new Uint8Array(p.getMappedRange().slice(0))}finally{p.destroy()}}return{encode:d,run(m){let g=e.createCommandEncoder();d(g,m),e.queue.submit([g.finish()])},get(m){return c(m),s.get(m)},writeBuffer(m,g,p=0){let{size:v}=c(m,"buffer"),x=qv(g);if(!Number.isSafeInteger(p)||p<0||p%4||x.length%4||p+x.length>v)throw new RangeError("GPU buffer writes must be aligned and within the buffer");e.queue.writeBuffer(s.get(m),p,x)},writeTexture(m,g){let{width:p,height:v,format:x}=c(m,"texture"),b=qv(g),y=p*Ef.get(x);if(b.length!==y*v)throw new RangeError("GPU texture data size does not match its format and dimensions");e.queue.writeTexture({texture:s.get(m)},b,{bytesPerRow:y},[p,v])},readBuffer(m){let{size:g}=c(m,"buffer"),p=s.get(m);return u(g,(v,x)=>v.copyBufferToBuffer(p,0,x,0,g))},async readTexture(m){let{width:g,height:p,format:v}=c(m,"texture"),x=s.get(m),b=g*Ef.get(v),y=Iy(b,256),_=await u(y*p,(w,k)=>w.copyTextureToBuffer({texture:x},{buffer:k,bytesPerRow:y},[g,p]));if(b===y)return _;let A=new Uint8Array(b*p);for(let w=0;w<p;w++)A.set(_.subarray(w*y,w*y+b),w*b);return A},dispose:f}}var Kv=yr($v(),1),jy=Kv.default??globalThis[Symbol.for("ink-studio.selective-transparency")],Ny=["culledFragments","overlapPixels","crossingPixels","sortedPixels","layerBudgetPixels","fragmentBudgetPixels","pixelBudgetPixels"];function Ff(e,t,r){return`
struct LocalOrder {
  rect: vec4u,
  grid: vec4u, // allocated pixels, layers, tile size, tile columns
  cut: vec4f, // color threshold, depth bias, opaque input, diagnostics
  background: vec4f,
}
@group(${e}) @binding(0) var<uniform> localOrder: LocalOrder;
@group(${e}) @binding(1) var<storage, read_write> counts: array<atomic<u32>>;
@group(${e}) @binding(2) var<storage, ${r}> records: array<vec4u>;
@group(${e}) @binding(3) var<storage, ${t}> counters: array<atomic<u32>>;
@group(${e}) @binding(4) var opaqueSurface: texture_2d<f32>;

fn localPixel(pixel: vec2u) -> u32 {
  if (any(pixel < localOrder.rect.xy) || any(pixel >= localOrder.rect.xy + localOrder.rect.zw)) {
    return 0xffffffffu;
  }
  let within = pixel - localOrder.rect.xy;
  return within.y * localOrder.rect.z + within.x;
}
fn recordStat(pixel: vec2u, channel: u32) {
  if (localOrder.cut.w > 0.5) {
    let tile = pixel / localOrder.grid.z;
    atomicAdd(&counters[(tile.y * localOrder.grid.w + tile.x) * ${Ny.length}u + channel],1u);
  }
}
fn backdrop(pixel: vec2u) -> vec4f {
  if (localOrder.cut.z > 0.5) {
    let opaque = textureLoad(opaqueSurface,vec2i(pixel),0);
    if (opaque.a > 0.0) { return vec4f(opaque.rgb,1.0); }
  }
  return localOrder.background;
}
`}var Gy=Ff(1,"read_write","read_write")+`
fn captureLocal(pixel: vec2u, rank: u32, depth: f32, rgb: vec3f, alpha: f32) {
  if (localOrder.cut.z > 0.5) {
    let opaque = textureLoad(opaqueSurface,vec2i(pixel),0).a;
    if (opaque > 0.0 && depth > opaque + localOrder.cut.y) {
      recordStat(pixel,0u);
      discard;
    }
  }
  let index = localPixel(pixel);
  if (index != 0xffffffffu) {
    let slot = atomicAdd(&counts[index],1u);
    if (index < localOrder.grid.x && slot < localOrder.grid.y) {
      records[index * localOrder.grid.y + slot] =
        vec4u(rank,bitcast<u32>(depth),pack4x8unorm(vec4f(rgb,1.0)),bitcast<u32>(alpha));
    }
  }
}
`,Xv=`
@vertex
fn vertex(@builtin(vertex_index) id: u32) -> @builtin(position) vec4f {
  let points = array<vec2f,3>(vec2f(-1,-1),vec2f(3,-1),vec2f(-1,3));
  return vec4f(points[id],0,1);
}
`,J3=Xv+Ff(0,"read_write","read_write")+`
@fragment
fn fragment(@builtin(position) position: vec4f) -> @location(0) vec4f {
  return backdrop(vec2u(position.xy));
}
`,Z3=Xv+Ff(0,"read_write","read_write")+`
@group(0) @binding(5) var centerColor: texture_2d<f32>;

fn precedes(a: vec4u,b: vec4u) -> bool {
  return a.y>b.y || (a.y==b.y && a.x<b.x);
}
fn colorDistance(a: vec3f,b: vec3f) -> f32 {
  let delta = abs(a-b);
  return max(delta.x,max(delta.y,delta.z));
}

@fragment
fn fragment(@builtin(position) position: vec4f) -> @location(0) vec4f {
  let pixel = vec2u(position.xy);
  let center = textureLoad(centerColor,vec2i(pixel),0);
  let index = localPixel(pixel);
  if (index == 0xffffffffu) { return center; }
  let count = atomicLoad(&counts[index]);
  if (count < 2u) { return center; }
  recordStat(pixel,1u);
  if (index >= localOrder.grid.x) { recordStat(pixel,6u); return center; }
  if (count > localOrder.grid.y) { recordStat(pixel,4u); return center; }
  var stack: array<vec4u,8>;
  let base = index*localOrder.grid.y;
  var bound = 0.0;
  // Fragments can execute in any order. The raster instance rank is the
  // painter order and the depth key is the order at this pixel.
  for (var i=0u; i<count; i++) {
    let a = records[base+i];
    stack[i] = a;
    for (var j=0u; j<i; j++) {
      let b = stack[j];
      if (a.y != b.y && (a.x < b.x) != precedes(a,b)) {
        bound += bitcast<f32>(a.w)*bitcast<f32>(b.w)*
          colorDistance(unpack4x8unorm(a.z).rgb,unpack4x8unorm(b.z).rgb);
      }
    }
  }
  if (bound <= 0.0 || bound < localOrder.cut.x) { return center; }
  recordStat(pixel,2u);
  for (var i=1u; i<count; i++) {
    let next = stack[i];
    var j = i;
    while (j > 0u && precedes(next,stack[j-1u])) {
      stack[j] = stack[j-1u];
      j -= 1u;
    }
    stack[j] = next;
  }
  var color = backdrop(pixel).rgb;
  for (var i=0u; i<count; i++) {
    let layer = stack[i];
    color = mix(color,unpack4x8unorm(layer.z).rgb,bitcast<f32>(layer.w));
  }
  if (colorDistance(center.rgb,color) <= localOrder.cut.x) { return center; }
  recordStat(pixel,3u);
  return vec4f(color,1.0);
}
`;var Tn=256,Xi=Tn/2;var Uy=`
@group(0) @binding(0) var<storage, read_write> draw: array<atomic<u32>, 4>;
@group(0) @binding(1) var<storage, read_write> dispatch: array<u32>;

@compute @workgroup_size(1)
fn main() {
  let count = atomicLoad(&draw[1]);
  atomicStore(&draw[0], 4u);
  var tiles = 0u;
  if (count > 0u) {
    let required = (count + ${Tn-1}u) / ${Tn}u;
    tiles = 1u << (32u - countLeadingZeros(required - 1u));
  }
  for (var i = 0u; i < arrayLength(&dispatch) / 3u; i++) {
    dispatch[i * 3u] = select(0u, tiles, (1u << i) <= tiles);
    dispatch[i * 3u + 1u] = 1u;
    dispatch[i * 3u + 2u] = 1u;
  }
}
`,qy=`
struct Stage { span: u32, stride: u32, padding: vec2u }
@group(0) @binding(0) var<storage, read_write> keys: array<vec4u>;
@group(0) @binding(1) var<storage, read> draw: array<u32, 4>;
@group(0) @binding(2) var<uniform> stage: Stage;
var<workgroup> tile: array<vec4u, ${Tn}>;

// Positive f32 depth has the same order as its unsigned bits. Empty lanes
// carry zero and sort behind every visible sample.
fn precedes(a: vec4u, b: vec4u) -> bool {
  return a.x > b.x || (a.x == b.x && (a.y < b.y || (a.y == b.y && a.z < b.z)));
}
fn firstOfPair(thread: u32, stride: u32) -> u32 {
  return (thread / stride) * (stride * 2u) + thread % stride;
}
fn tileStep(base: u32, thread: u32, span: u32, stride: u32) {
  let lo = firstOfPair(thread, stride);
  let hi = lo + stride;
  let a = tile[lo];
  let b = tile[hi];
  let forward = ((base + lo) & span) == 0u;
  if (select(precedes(a, b), precedes(b, a), forward)) {
    tile[lo] = b;
    tile[hi] = a;
  }
}

@compute @workgroup_size(${Xi})
fn seed(@builtin(workgroup_id) group: vec3u, @builtin(local_invocation_index) lane: u32) {
  let base = group.x * ${Tn}u;
  let second = lane + ${Xi}u;
  let count = draw[1];
  // The previous frame can have more visible splats. Always initialize padding.
  tile[lane] = select(vec4u(0u), keys[base + lane], base + lane < count);
  tile[second] = select(vec4u(0u), keys[base + second], base + second < count);
  workgroupBarrier();
  for (var span = 2u; span <= ${Tn}u; span *= 2u) {
    for (var stride = span / 2u; stride > 0u; stride /= 2u) {
      tileStep(base, lane, span, stride);
      workgroupBarrier();
    }
  }
  keys[base + lane] = tile[lane];
  keys[base + second] = tile[second];
}

@compute @workgroup_size(${Xi})
fn crossTile(@builtin(global_invocation_id) id: vec3u) {
  let lo = firstOfPair(id.x, stage.stride);
  let hi = lo + stage.stride;
  let a = keys[lo];
  let b = keys[hi];
  let forward = (lo & stage.span) == 0u;
  if (select(precedes(a, b), precedes(b, a), forward)) {
    keys[lo] = b;
    keys[hi] = a;
  }
}

@compute @workgroup_size(${Xi})
fn finishTile(@builtin(workgroup_id) group: vec3u, @builtin(local_invocation_index) lane: u32) {
  let base = group.x * ${Tn}u;
  let second = lane + ${Xi}u;
  tile[lane] = keys[base + lane];
  tile[second] = keys[base + second];
  workgroupBarrier();
  for (var stride = ${Xi}u; stride > 0u; stride /= 2u) {
    tileStep(base, lane, stage.span, stride);
    workgroupBarrier();
  }
  keys[base + lane] = tile[lane];
  keys[base + second] = tile[second];
}
`;var ai=4,uk=16*ai,fk=8*ai,dk=20*ai,pk=4*ai,hk=4*ai;var mk=3*ai,vk=24*ai;var bk=Object.freeze({bytes:0,cpuMs:0});function n_(e,t){let r=new DataView(e.buffer,e.byteOffset,e.byteLength);if(e.length<9||r.getUint32(0,!0)!==4247762216)throw new Error("Invalid Zstandard frame");let a=e[4],i=!!(a&32),n=a>>6;if([0,1,2,4][a&3]||a&8)throw new Error("Unsupported Zstandard frame dictionary or flags");let o=5;if(!i){let c=e[o++],d=2**(10+(c>>3));if(d+d/8*(c&7)>Math.max(t,8*1024*1024))throw new RangeError("Zstandard window exceeds the SPZ stream limit")}let l=n?2**n:i?1:0;if(o+l>e.length)throw new Error("Truncated Zstandard frame header");if(l){let c=0;for(let d=l-1;d>=0;d--)c=c*256+e[o+d];if(l===2&&(c+=256),c!==t)throw new Error("Zstandard frame size does not match the SPZ stream");o+=l}let f=!1;for(;!f;){if(o+3>e.length)throw new Error("Truncated Zstandard block header");let c=e[o]|e[o+1]<<8|e[o+2]<<16;f=!!(c&1);let d=c>>1&3,u=c>>3;if(d===3||u>128*1024)throw new Error("Invalid Zstandard block");o+=3+(d===1?1:u)}if(a&4&&(o+=4),o!==e.length)throw new Error("Invalid Zstandard frame extent")}async function rb(e,t){n_(e,t);let{Decompress:r}=await Promise.resolve().then(()=>(tb(),eb)),a=new Uint8Array(t),i=0;if(new r(s=>{if(i+s.length>t)throw new RangeError("Zstandard output exceeds the SPZ stream size");a.set(s,i),i+=s.length}).push(e,!0),i!==t)throw new Error("Zstandard output does not match the SPZ stream size");return a}var If=768*1024*1024,ts=4e6,ib=.28209479177387814,ob=1347635022,Vc=new Map([["char",["getInt8",1]],["uchar",["getUint8",1]],["short",["getInt16",2]],["ushort",["getUint16",2]],["int",["getInt32",4]],["uint",["getUint32",4]],["float",["getFloat32",4]],["double",["getFloat64",8]]]);for(let[e,t]of Object.entries({int8:"char",uint8:"uchar",int16:"short",uint16:"ushort",int32:"int",uint32:"uint",float32:"float",float64:"double"}))Vc.set(e,Vc.get(t));function rs(e){if(typeof e=="string"){if(e.length>If)throw new RangeError("Gaussian file exceeds the byte limit");e=new TextEncoder().encode(e)}let t=e instanceof ArrayBuffer?new Uint8Array(e):ArrayBuffer.isView(e)?new Uint8Array(e.buffer,e.byteOffset,e.byteLength):null;if(!t||t.length>If)throw new RangeError("Expected Gaussian file bytes within the byte limit");return t}var Hi=e=>new DataView(e.buffer,e.byteOffset,e.byteLength);function Kc(e,t){if(!Number.isSafeInteger(t)||t<1||t>ts)throw new RangeError("Gaussian maxPoints must be between 1 and "+ts);if(!Number.isSafeInteger(e)||e<1||e>t)throw new RangeError("Gaussian point count is empty or exceeds maxPoints")}function sb(e,t,r){return{format:r,count:e,degree:t,positions:new Float32Array(e*3),scales:new Float32Array(e*3),rotations:new Float32Array(e*4),opacity:new Float32Array(e),dc:new Float32Array(e*3),sh:new Float32Array(e*3*((t+1)**2-1))}}function i_(e){let r=new TextDecoder().decode(e.subarray(0,65536)),a=/^end_header[ \t]*\r?$/m.exec(r);if(!a)throw new Error("Gaussian PLY header is missing or too large");let i=r.indexOf(`
`,a.index+a[0].length);if(i<0)throw new Error("Gaussian PLY header must end with a newline");let n=r.slice(0,i+1);if(/[^\x09\x0a\x0d\x20-\x7e]/.test(n))throw new Error("Expected an ASCII PLY header");let[s,...o]=n.trim().split(/\r?\n/);if(s.trim()!=="ply")throw new Error("Invalid PLY signature");let l,f,c=0,d=new Map;for(let u of o){let[m,g,p]=u.trim().split(/\s+/);if(m==="format"){if(l||p!=="1.0"||!["ascii","binary_little_endian","binary_big_endian"].includes(g))throw new Error("Unsupported Gaussian PLY format");l=g}else if(m==="element"){if(f!==void 0)break;if(g!=="vertex")throw new Error("Gaussian PLY requires vertex as the first element");f=Number(p)}else if(m==="property"){if(f===void 0||!Vc.has(g)||!p||d.has(p))throw new Error("Gaussian PLY requires unique scalar vertex fields");let[v,x]=Vc.get(g);d.set(p,{getter:v,column:d.size,offset:c}),c+=x}}if(!l||f===void 0)throw new Error("Gaussian PLY format or vertex element is missing");return{format:l,count:f,stride:c,properties:d,offset:n.length}}function o_(e,t){let r=new TextDecoder,a=t;return()=>{for(;a<e.length&&e[a]<=32;)a++;let i=a;for(;a<e.length&&e[a]>32;)a++;if(a===i||a-i>64)throw new Error("Truncated or invalid ASCII Gaussian PLY data");let n=r.decode(e.subarray(i,a));if(!/^[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?$/.test(n))throw new Error("Invalid number in ASCII Gaussian PLY");return Number(n)}}var Qo=e=>Number.isFinite(Math.fround(e)),as=(e,t,r)=>Math.min(r,Math.max(t,e));function Xc(e,{maxPoints:t=ts}={}){let r=rs(e),{format:a,count:i,stride:n,properties:s,offset:o}=i_(r);Kc(i,t);let l=["x","y","z","scale_0","scale_1","scale_2","rot_1","rot_2","rot_3","rot_0","opacity","f_dc_0","f_dc_1","f_dc_2"];if(l.some(w=>!s.has(w)))throw new Error("PLY is missing Gaussian fields (position, scale, rotation, opacity or f_dc)");let f=[...s.keys()].filter(w=>/^f_rest_\d+$/.test(w)).length,c=Math.sqrt(f/3+1)-1;if(!Number.isInteger(c)||c>4||Array.from({length:f},(w,k)=>k).some(w=>!s.has("f_rest_"+w)))throw new Error("Gaussian PLY spherical harmonic fields must be contiguous through degree 4");let d=l.map(w=>s.get(w)),u=Array.from({length:f},(w,k)=>s.get("f_rest_"+k)),m=a==="ascii";if(m?r.length-o<i*s.size:r.length-o<i*n)throw new Error("Truncated Gaussian PLY vertices");let g=Hi(r),p=a==="binary_little_endian",v=m?o_(r,o):null,x=m?new Float64Array(s.size):null,b=sb(i,c,"ply"),y=new Float64Array(l.length),_=o,A=w=>m?x[w.column]:g[w.getter](_+w.offset,p);for(let w=0;w<i;w++,_+=n){if(m)for(let T=0;T<x.length;T++)x[T]=v();for(let T=0;T<l.length;T++)y[T]=A(d[T]);if(!y.every(Qo))throw new Error("Non-finite Gaussian PLY vertex "+w);for(let T=0;T<3;T++){b.positions[w*3+T]=y[T];let R=Math.exp(y[3+T]);if(!Qo(R)||Math.fround(R)<=0)throw new Error("Invalid Gaussian scale at vertex "+w);b.scales[w*3+T]=R,b.dc[w*3+T]=y[11+T]}let k=Math.hypot(y[6],y[7],y[8],y[9]);if(!k)throw new Error("Invalid Gaussian quaternion at vertex "+w);for(let T=0;T<4;T++)b.rotations[w*4+T]=y[6+T]/k;b.opacity[w]=1/(1+Math.exp(-y[10]));for(let T=0;T<f;T++){let R=A(u[T]),h=f/3;if(!Qo(R))throw new Error("Non-finite Gaussian PLY harmonic at vertex "+w);b.sh[w*f+T%h*3+Math.floor(T/h)]=R}}return b}async function s_(e,t,r){if(e==="zstd")return rb(t,r);let a;try{a=new DecompressionStream(e)}catch{throw new Error("This runtime cannot decompress "+e+" SPZ. Supply a decompressor or use PLY.")}let i=new Blob([t]).stream().pipeThrough(a).getReader(),n=[],s=0;try{for(;;){let{value:f,done:c}=await i.read();if(c)break;if(s+=f.length,s>r)throw new RangeError("SPZ decompressed data exceeds the byte limit");n.push(f)}}finally{await i.cancel(),i.releaseLock()}let o=new Uint8Array(s),l=0;for(let f of n)o.set(f,l),l+=f.length;return o}function c_(e,t,r){let a=Hi(e);if(e.length<(r?16:32)||a.getUint32(0,!0)!==ob)throw new Error("Invalid SPZ signature");let i=a.getUint32(4,!0),n=a.getUint32(8,!0),s=e[12],o=e[13],l=e[14];if(Kc(n,t),(r?i<1||i>3:i!==4)||s>4||o>24)throw new Error("Unsupported SPZ version or attribute layout");let f=[i===1?6:9,1,3,3,i<3?3:4,3*((s+1)**2-1)];return{version:i,count:n,degree:s,fractional:o,flags:l,widths:f}}async function l_(e,t,r){let{count:a,widths:i}=t,n=Hi(e),s=e[15],o=n.getUint32(16,!0),l=i.map(u=>u*a).filter(Boolean);if(o<32||o+s*16>e.length||s!==l.length)throw new Error("Invalid SPZ stream table");let f=[],c=o+s*16;for(let u=0;u<s;u++){let m=Number(n.getBigUint64(o+u*16,!0)),g=Number(n.getBigUint64(o+u*16+8,!0));if(!m||m>e.length-c||g!==l[u])throw new Error("Invalid SPZ stream size");f.push(e.subarray(c,c+m)),c+=m}if(c!==e.length)throw new Error("Unexpected trailing SPZ stream data");let d=[];for(let u=0;u<s;u++){let m=rs(await r("zstd",f[u],l[u]));if(m.length!==l[u])throw new Error("Incorrect SPZ decompressed stream size");d.push(m)}return d}function u_(e){let t=e&32768?-1:1,r=e>>10&31,a=e&1023;if(r===31)throw new Error("Non-finite SPZ half-float position");return t*(r?2**(r-15)*(1+a/1024):2**-24*a)}function f_(e,t,r,a,i){let n=r*a,s=r*4,o=0;if(a===3){for(let l=0;l<3;l++){let f=e[n+l]/127.5-1;i[s+l]=f,o+=f*f}i[s+3]=Math.sqrt(Math.max(0,1-o))}else{let l=t.getUint32(n,!0),f=l>>>30;for(let c=3;c>=0;c--){if(c===f)continue;let d=(l&511)/(511*Math.SQRT2)*(l&512?-1:1);i[s+c]=d,o+=d*d,l>>>=10}i[s+f]=Math.sqrt(Math.max(0,1-o))}if(o>1)for(let l=0;l<4;l++)i[s+l]/=Math.sqrt(o)}async function Hc(e,{maxPoints:t=ts,decompress:r=s_}={}){let a=rs(e),i=a[0]===31&&a[1]===139;if(i&&(Kc(1,t),a=rs(await r("gzip",a,Math.min(If,16+92*t))),a.length>16+92*t))throw new RangeError("SPZ decompressed data exceeds the byte limit");let n=c_(a,t,i),{count:s,degree:o,version:l,fractional:f,flags:c,widths:d}=n,u;if(i){let w=16;if(u=d.map(k=>{let T=a.subarray(w,w+k*s);return w+=k*s,T}),w>a.length||w!==a.length&&!(c&2))throw new Error("Invalid SPZ attribute sizes")}else u=await l_(a,n,r);let[m,g,p,v,x,b]=u,y=Hi(m),_=Hi(x),A=sb(s,o,"spz");A.version=l,A.antialiased=!!(c&1),A.hasExtensions=!!(c&2);for(let w=0;w<s;w++){for(let k=0;k<3;k++){let T=w*3+k;if(l===1)A.positions[T]=u_(y.getUint16(T*2,!0));else{let R=T*3,h=m[R]|m[R+1]<<8|m[R+2]<<16;A.positions[T]=(h<<8>>8)*2**-f}A.scales[T]=Math.exp(v[T]/16-10),A.dc[T]=(p[T]/255-.5)/.15}A.opacity[w]=g[w]/255,f_(x,_,w,d[4],A.rotations)}for(let w=0;w<A.sh.length;w++)A.sh[w]=(b[w]-128)/128;return A}async function Bf(e,t){let r=rs(e);if(r[0]===112&&r[1]===108&&r[2]===121)return Xc(r,t);if(r[0]===31&&r[1]===139||r.length>=4&&Hi(r).getUint32(0,!0)===ob)return Hc(r,t);throw new Error("Unsupported Gaussian asset. Expected PLY or a file with a valid SPZ signature.")}function $c(e,t){if(!e)return null;if(e.length!==3||!Array.from(e).every(Qo)||!Math.hypot(...e))throw new TypeError("Gaussian viewDirection must be a nonzero XYZ vector");let r=as(e[2]/Math.hypot(...e),-1,1),a=Math.atan2(e[1],e[0]),i=[],n=[[1]],s=[1];for(let o=1;o<=2*t;o++)s[o]=s[o-1]*o;for(let o=1;o<=t;o++){n[o]=[],n[o][o]=-(2*o-1)*Math.sqrt(1-r*r)*n[o-1][o-1],n[o][o-1]=(2*o-1)*r*n[o-1][o-1];for(let l=0;l<o-1;l++)n[o][l]=((2*o-1)*r*n[o-1][l]-(o+l-1)*n[o-2][l])/(o-l);for(let l=-o;l<=o;l++){let f=Math.abs(l),c=l<0?Math.SQRT2*Math.sin(f*a):l>0?Math.SQRT2*Math.cos(f*a):1;i.push(c*n[o][f]*Math.sqrt((2*o+1)/(4*Math.PI)*s[o-f]/s[o+f]))}}return i}var Df=new Map;function Yc(e,t){let r=(t+1)**2-1;if(!r||e.every((i,n)=>i.every((s,o)=>Math.abs(s-(n===o?1:0))<1e-9)))return null;if(!Df.has(t)){let i=[],n=2*Math.PI/9;for(let[s,o]of[[-.906179845938664,.236926885056189],[-.538469310105683,.478628670499366],[0,.568888888888889],[.538469310105683,.478628670499366],[.906179845938664,.236926885056189]]){let l=Math.sqrt(1-s*s);for(let f=0;f<9;f++){let c=[l*Math.cos(f*n),l*Math.sin(f*n),s];i.push({ray:c,projected:$c(c,t).map(d=>d*o*n)})}}Df.set(t,i)}let a=Array.from({length:r},()=>new Float64Array(r));for(let{ray:i,projected:n}of Df.get(t)){let s=e.map(l=>l[0]*i[0]+l[1]*i[1]+l[2]*i[2]),o=$c(s,t);for(let l=1;l<=t;l++){let f=l*l-1,c=(l+1)**2-1;for(let d=f;d<c;d++)for(let u=f;u<c;u++)a[d][u]+=n[d]*o[u]}}return a}var ns=e=>e<=.0031308?e*12.92:1.055*e**(1/2.4)-.055;function es(e,t,r,a,i,n){let s=.5+ib*e[r*3+a];if(i)for(let o=0;o<i.length;o++)s+=i[o]*t[(r*i.length+o)*3+a];return s=as(s,0,1),Math.round((n?ns(s):s)*255)}var ab=new WeakMap;function cb(e,t,{eye:r,back:a,ortho:i},n,s){if(i){let d=ab.get(a);if(d?.degree===n&&d.up===s&&d.direction.every((u,m)=>u===a[m]))return d.basis}let o=t*16,l=i?a.map(d=>-d):r.map((d,u)=>e.data[o+u]-d),f=s==="z"?[l[0],-l[2],l[1]]:l,c=Math.hypot(...f)?$c(f,n):null;return i&&ab.set(a,{degree:n,up:s,direction:Array.from(a),basis:c}),c}function lb(e,t,r){let{count:a,degree:i,dc:n,sh:s,up:o,linear:l}=e.gaussianHarmonics??{};if(!Number.isInteger(t)||t<0||t>=a||!n)throw new RangeError("Inspecting Gaussian color needs a live imported splat index");let f=cb(e,t,r,i,o);return{base:[0,1,2].map(c=>es(n,s,t,c,null,l?.[t])),rgb:[0,1,2].map(c=>es(n,s,t,c,f,l?.[t]))}}var nb=e=>e<=.04045?e/12.92:((e+.055)/1.055)**2.4;function Lf(e,t,r){let{count:a,degree:i,dc:n,sh:s,up:o,linear:l,available:f}=e.gaussianHarmonics;if(!i||t>=a||f&&!f[t])return;let c=cb(e,t,r,i,o);if(!c)return;let d=[0,0,0];for(let u=0;u<3;u++){let m=.5+ib*n[t*3+u],g=m;for(let x=0;x<c.length;x++)g+=c[x]*s[(t*c.length+x)*3+u];let p=as(m,0,1),v=as(g,0,1);d[u]=l?.[t]?v-p:nb(v)-nb(p)}return d.some(Boolean)?d:void 0}var d_=[791063,3360082,7308688,12373456,16054517];function Of(e,{size:t=6,up:r="y",viewDirection:a,colorMode:i="baked",palette:n=d_,objectId:s}={}){let{count:o,positions:l,scales:f,rotations:c,opacity:d,dc:u,sh:m,degree:g}=e;if(Kc(o,ts),!Number.isInteger(g)||g<0||g>4)throw new TypeError("Invalid Gaussian SH degree");let p=(g+1)**2-1;if(![[l,3],[f,3],[c,4],[d,1],[u,3],[m,3*p]].every(([h,E])=>h instanceof Float32Array&&h.length===o*E))throw new TypeError("Invalid Gaussian cloud attributes");if(!Qo(t)||t<=0||!["y","z"].includes(r))throw new TypeError("Invalid Gaussian world size or up axis");if(!["baked","rgb","palette"].includes(i))throw new TypeError("Invalid Gaussian color mode");if(!(Array.isArray(n)||ArrayBuffer.isView(n))||!n.length||n.length>64||!Array.from(n).every(h=>Number.isInteger(h)&&h>=0&&h<=16777215))throw new TypeError("Gaussian palette needs one to 64 packed RGB swatches");if(s!==void 0&&(typeof s!="string"||!s.trim()||s.length>256))throw new TypeError("Gaussian object ID needs a nonempty name");let v=Array.from(n),x=[1/0,1/0,1/0],b=[-1/0,-1/0,-1/0],y=0;for(let h=0;h<l.length;h++){let E=h%3;x[E]=Math.min(x[E],l[h]),b[E]=Math.max(b[E],l[h]),y=Math.max(y,f[h])}let _=x.map((h,E)=>(h+b[E])*.5),A=Math.max(...b.map((h,E)=>h-x[E]),6*y,1e-30),w=t/A,k=$c(a,g),T=new Float32Array(o*16),R=i==="baked"?null:new Int8Array(o*3);for(let h=0;h<o;h++){let E=h*3,F=h*4,B=h*16,z=c[F],M=c[F+1],S=c[F+2],I=c[F+3],D=(f[E]*w)**2,L=(f[E+1]*w)**2,P=(f[E+2]*w)**2,j=1-2*(M*M+S*S),U=2*(z*M-S*I),O=2*(z*S+M*I),q=2*(z*M+S*I),W=1-2*(z*z+S*S),Y=2*(M*S-z*I),K=2*(z*S-M*I),ae=2*(M*S+z*I),te=1-2*(z*z+M*M),pe=D*j*j+L*U*U+P*O*O,oe=D*j*q+L*U*W+P*O*Y,$=D*j*K+L*U*ae+P*O*te,ne=D*q*q+L*W*W+P*Y*Y,G=D*q*K+L*W*ae+P*Y*te,J=D*K*K+L*ae*ae+P*te*te;if(R){let V=f[E],Z=f[E+1],H=f[E+2],Q=Math.min(V,Z,H),Se=Math.max(V,Z,H),ge=Math.max(Math.min(V,Z),Math.min(Math.max(V,Z),H)),xe=Math.round(127*as((1-Q/Math.max(Q,ge,Number.MIN_VALUE)-.08)/.37,0,1));if(xe&&Se>0){let ye=V===Q?j:Z===Q?U:O,Te=V===Q?q:Z===Q?W:Y,Fe=V===Q?K:Z===Q?ae:te;R[E]=Math.round(ye*xe),R[E+1]=Math.round((r==="z"?Fe:Te)*xe),R[E+2]=Math.round((r==="z"?-Te:Fe)*xe)}}let X=(l[E+1]-_[1])*w,re=(l[E+2]-_[2])*w;T[B]=(l[E]-_[0])*w,T[B+1]=r==="z"?re:X,T[B+2]=r==="z"?-X:re,T[B+3]=d[h],T[B+4]=pe,T[B+5]=r==="z"?$:oe,T[B+6]=r==="z"?-oe:$,T[B+8]=r==="z"?J:ne,T[B+9]=r==="z"?-G:G,T[B+10]=r==="z"?ne:J,T[B+7]=es(u,m,h,0,k)|es(u,m,h,1,k)<<8|es(u,m,h,2,k)<<16}return{count:o,data:T,gaussianCloud:!0,seed:1,detail:14,radius:t,moving:new Int32Array,back:new Int32Array,bg:[v[0]>>16,v[0]>>8&255,v[0]&255],pal:v,...s!==void 0&&{renderMetadata:{objectIds:new Uint32Array(o).fill(1),objects:[null,s]}},...i!=="baked"&&{gaussianHarmonics:{count:o,degree:g,dc:u,sh:m,normals:R,up:r,colorMode:i},gaussianAppearanceDelta:Lf,gaussianHarmonicRotation:Yc},palName:"Imported Gaussian",dither:0,fog:{c:0,start:1,max:0},outline:{c:0,edge:0},cam:{target:[0,0,0],yaw:0,pitch:0,dist:t*2.15,sway:0}}}var db=yr(fb(),1);var pb=16,p_=pb*Float32Array.BYTES_PER_ELEMENT,Tk=Number.isFinite;var Ek=Math.sqrt(2*Math.log(2)),Ak=db.default??globalThis[Symbol.for("ink-studio.splat-codec")];var Rk=Object.freeze({maxPositionError:0,maxCovarianceError:0});var Sk=new Uint8Array(Uint16Array.of(1).buffer)[0]===1;function Jc(e,t,r){let{view:a,eye:i,tangent:n,ortho:s,clipNear:o,clipFar:l}=e,f=xn.rays(a,i,t,r,r/(2*n),s);return(c,d)=>{let{origin:u,direction:m,axial:g}=f(c,r-d);return{origin:u.map((p,v)=>p+m[v]*o/g),direction:m,maxDistance:(l-o)/g,soft:!0}}}var Nf=.018;function mb(e,t,{width:r,height:a}){if(!t?.gaussianHarmonics||typeof e?.pick!="function"||![r,a].every(n=>Number.isSafeInteger(n)&&n>0))throw new TypeError("A splat mask brush needs a live imported cloud and an art grid");let i=t.gaussianHarmonics.count;return function(s,o,l){if(!Array.isArray(s)||!s.length||s.some(p=>!Array.isArray(p)||p.length!==2||!p.every(Number.isFinite))||!Number.isFinite(l)||l<1||l>64)throw new RangeError("A splat brush needs screen points and a radius of 1\u201364 art pixels");let f=Jc(or(t,o,r,a),r,a),c=Math.min(3,Math.max(1,l/2)),d=new Set,u=new Set;function m(p,v){let x=Math.max(0,Math.ceil((p-l-.5)/c)),b=Math.min(Math.floor((r-.5)/c),Math.floor((p+l-.5)/c)),y=Math.max(0,Math.ceil((v-l-.5)/c)),_=Math.min(Math.floor((a-.5)/c),Math.floor((v+l-.5)/c));for(let A=y;A<=_;A++)for(let w=x;w<=b;w++){let k=w*c+.5,T=A*c+.5,R=A*(r+1)+w;if(d.has(R)||Math.hypot(k-p,T-v)>l)continue;d.add(R);let{dominant:h,contributions:E}=e.pick(t,{...f(k,T),threshold:Nf},o);if(!Number.isInteger(h?.index)||h.index<0||h.index>=i||h.weight<Nf)continue;let F=h.index*16,B=3*Math.sqrt(t.data[F+4]+t.data[F+8]+t.data[F+10]);for(let z of E)!Number.isInteger(z.index)||z.index<0||z.index>=i||z.weight<Nf||Math.abs(z.distance-h.distance)>B||u.add(z.index)}}let g;for(let[p,v]of s){let x=Math.min(r+l+1,Math.max(-l-1,p*r)),b=Math.min(a+l+1,Math.max(-l-1,v*a)),y=g?Math.max(1,Math.ceil(Math.hypot(x-g[0],b-g[1])/c)):1;for(let _=1;_<=y;_++){let A=_/y;m(g?g[0]+(x-g[0])*A:x,g?g[1]+(b-g[1])*A:b)}g=[x,b]}return u}}var Zc=(e,t)=>Object.freeze({count:e,indices:Object.freeze([...t].sort((r,a)=>r-a))});function vb(e,t,r){let a=mb(e,t,r),i=t.gaussianHarmonics.count,n=new Set,s=[],o=Zc(i,n);function l(){return o=Zc(i,n),o}function f(c,d,{radius:u=8,erase:m=!1}={}){let g=new Set([...a(c,d,u)].filter(p=>n.has(p)===m));if(!g.size)return o;for(let p of g)m?n.delete(p):n.add(p);return s.push({indices:g,erase:m}),l()}return Object.freeze({stroke:f,get mask(){return o},get canUndo(){return s.length>0},undo(){let c=s.pop();if(!c)return o;for(let d of c.indices)c.erase?n.add(d):n.delete(d);return l()},clear(){return n.size?(s.push({indices:new Set(n),erase:!0}),n.clear(),l()):o}})}function bb(e,t,r,{slots:a=3,masks:i=[]}={}){let n=mb(e,t,r),s=t.gaussianHarmonics.count;if(!Number.isInteger(a)||a<1||a>6||!Array.isArray(i)||i.length>a)throw new RangeError("Choose 1\u2013"+6+" material brush slots");let o=new Uint8Array(s),l=Array.from({length:a},()=>new Set),f=[];for(let[p,v]of i.entries())ku(v,s,x=>{if(o[x])throw new RangeError("Initial material masks must be non-overlapping");o[x]=p+1,l[p].add(x)});let c=Object.freeze(l.map(p=>Zc(s,p)));function d(p,v,x){let b=o[p];b&&(l[b-1].delete(p),x.add(b-1)),o[p]=v,v&&(l[v-1].add(p),x.add(v-1))}function u(p){return p.size&&(c=Object.freeze(c.map((v,x)=>p.has(x)?Zc(s,l[x]):v))),c}function m(p){if(!Number.isInteger(p)||p<0||p>=a)throw new RangeError("Choose an existing material brush slot");return p+1}function g(p,v,x){let b=new Map,y=new Set;for(let _ of p){let A=o[_];(x?A!==v:A===v)||(b.set(_,A),d(_,x?0:v,y))}return b.size&&f.push(b),u(y)}return Object.freeze({get masks(){return c},get canUndo(){return f.length>0},stroke(p,v,x,{radius:b=8,erase:y=!1}={}){let _=m(p);return g(n(v,x,b),_,y)},clear(p){let v=m(p);return g(l[p],v,!0)},undo(){let p=new Set,v=f.pop();if(v)for(let[x,b]of v)d(x,b,p);return u(p)}})}var Gf=.018,gb=(e,t)=>e>=0&&e<1&&t>=0&&t<1;function m_(e,[t,r,a]){let{view:i,projection:n}=e,s=-(i[2]*t+i[6]*r+i[10]*a+i[14]);if(s<e.clipNear||s>e.clipFar)return null;let o=e.ortho?1:s,l=.5+.5*(i[0]*t+i[4]*r+i[8]*a+i[12])*n[0]/o,f=.5-.5*(i[1]*t+i[5]*r+i[9]*a+i[13])*n[5]/o;return gb(l,f)?[l,f]:null}function xb(e,t,{width:r,height:a}){if(!t?.gaussianHarmonics||typeof e?.pick!="function"||![r,a].every(l=>Number.isSafeInteger(l)&&l>0))throw new TypeError("A Gaussian color inspector needs a live imported world and palette grid size");let i=null;function n(l,f,c,d){let u=Jc(l,r,a)(f*r,c*a);return e.pick(t,{...u,threshold:Gf},d)}function s(l,f,c={}){let d=gb(l,f)?n(or(t,c,r,a),l,f,c).dominant:null;return i=d&&d.weight>=Gf&&d.index>=0&&d.index<t.gaussianHarmonics.count?Object.freeze({index:d.index,point:Object.freeze(d.point.slice())}):null,i}function o(l,f){if(!i)return null;let c=or(t,l,r,a),d=Or(c),{index:u,point:m}=i,g=m_(c,m),p={selection:i,index:u,uv:g,back:d.back,...lb(t,u,{...d,ortho:c.ortho})};if(!g)return{...p,state:"offscreen"};let v=Math.floor(g[0]*r),x=Math.floor(g[1]*a),{contributions:b}=n(c,(v+.5)/r,(x+.5)/a,l);if(!b.some(h=>h.index===u&&h.weight>=Gf))return{...p,state:"obscured"};let y=f(v,x),_=y?y[0]<<16|y[1]<<8|y[2]:-1,A=t.pal.indexOf(_),w=l.gaussianColor!=="baked"&&ji(t,l.gaussianMaterials??t.gaussianMaterials),k=w&&w.palettes[w.rows[u*4+3]-1],T=(l.splatPaint??t.splatPaint)?.ramp?.indexOf(_)??-1,R=A<0?Math.max(T,k?.indexOf(_)??-1):-1;return{...p,state:"visible",pixel:[v,x],swatch:A>=0||R>=0?{index:Math.max(A,R),rgb:[y[0],y[1],y[2]],...R>=0&&{ramp:!0}}:null}}return Object.freeze({select:s,inspect:o,clear(){i=null}})}function yb(e,t){if(!e?.swatch||!t?.swatch||e.selection!==t.selection||e.swatch.rgb.every((s,o)=>s===t.swatch.rgb[o]))return null;let r=e.back.reduce((s,o,l)=>s+o*t.back[l],0),a=Math.acos(Math.max(-1,Math.min(1,r)))*180/Math.PI;if(a<.001||a>2.00001)return null;let i=[.3,.55,.15],n=Math.sqrt(e.swatch.rgb.reduce((s,o,l)=>s+i[l]*(o-t.swatch.rgb[l])**2,0));return n<24?null:{from:e.swatch,to:t.swatch,degrees:a,distance:n}}var ii="KHR_gaussian_splatting",Uf=ii+":",qf=["srgb_rec709_display","lin_rec709_display"],_b={5120:[1,"getInt8",127],5121:[1,"getUint8",255],5122:[2,"getInt16",32767],5123:[2,"getUint16",65535],5125:[4,"getUint32"],5126:[4,"getFloat32"]},wb=[5121,5123,5125],Yi=[5126],Wf=4e6,v_=[ii,"KHR_mesh_quantization","KHR_texture_transform","KHR_materials_unlit"];function kb(e){let t=(e.extensionsRequired??[]).filter(r=>!v_.includes(r));if(t.length)throw new TypeError("Unsupported required glTF extensions: "+t.join(", "))}var is=e=>Number.isSafeInteger(e)&&e>=0,Qc=e=>Math.min(1,Math.max(0,e)),Tb=e=>e?.asset?.extras?.inkStudioScanSurface===1;function b_(e){return(e?.meshes??[]).some(t=>t?.primitives?.some(r=>Object.hasOwn(r?.extensions??{},ii)))}function Eb(e,t){let r=new DataView(t.buffer,t.byteOffset,t.byteLength),{accessors:a=[],bufferViews:i=[]}=e;function n(s,o,l){let f=i[s],c=f?.byteOffset??0;if(f?.buffer!==0||![c,o,l,f.byteLength].every(is)||o+l>f.byteLength||c+o+l>r.byteLength)throw new RangeError("glTF accessor exceeds its buffer view");return c+o}return function(o,l,f,c,d){let u=a[o],m=l==="SCALAR"?1:l==="MAT4"?16:Number(l.slice(-1));if(u?.type!==l||!f.includes(u.componentType)||(u.componentType===5126?u.normalized:c!==void 0&&!!u.normalized!==c)||!is(u.count)||!u.count||u.count>Wf)throw new TypeError("Invalid glTF accessor for "+d);let[g,p,v]=_b[u.componentType],x=m*g,b=i[u.bufferView]?.byteStride??x;if(!is(b)||b<x||b%g)throw new RangeError("Invalid glTF stride for "+d);let y=u.bufferView===void 0?null:n(u.bufferView,u.byteOffset??0,x+b*(u.count-1)),_,A;if(u.sparse){let{count:w,indices:k,values:T}=u.sparse,R=k?.componentType;if(!wb.includes(R)||!is(w)||w<1||w>u.count||!T)throw new RangeError("Invalid sparse glTF accessor for "+d);let[h,E]=_b[R],F=n(k.bufferView,k.byteOffset??0,w*h);A=n(T.bufferView,T.byteOffset??0,w*x),_=new Map;let B=-1;for(let z=0;z<w;z++){let M=r[E](F+h*z,!0);if(M<=B||M>=u.count)throw new RangeError("Invalid sparse glTF indices for "+d);_.set(M,z),B=M}}return{count:u.count,get(w,k=0){let T=_?.get(w);if(T===void 0&&y===null)return 0;let R=T===void 0?y+w*b:A+T*x,h=r[p](R+k*g,!0);if(!Number.isFinite(h))throw new RangeError("Nonfinite glTF "+d);return u.normalized?Math.max(-1,h/v):h}}}}function Vf(e,t,r,a){return[0,1,2].map(i=>e[i]*t+e[i+4]*r+e[i+8]*a+e[i+12])}function g_(e,t,r){let a=e.extensions[ii];if(e.mode!==0||!a||a.kernel!=="ellipse"||!qf.includes(a.colorSpace)||(a.projection??"perspective")!=="perspective"||(a.sortingMethod??"cameraDistance")!=="cameraDistance")throw new TypeError("Unsupported KHR_gaussian_splatting ellipse primitive settings");let i=(c,d,u,m)=>{let g=t(e.attributes[Uf+c],d,u,m,Uf+c);if(g.count!==r.count)throw new RangeError("Gaussian attribute count differs from POSITION for "+c);return g},n=i("ROTATION","VEC4",[5120,5122,5126],!0),s=i("SCALE","VEC3",[5121,5123,5126]),o=i("OPACITY","SCALAR",[5121,5123,5126],!0),l=[i("SH_DEGREE_0_COEF_0","VEC3",Yi)],f=0;for(let c=1;c<=3;c++){let d=Array.from({length:2*c+1},(u,m)=>"SH_DEGREE_"+c+"_COEF_"+m);if(d.some(u=>e.attributes[Uf+u]!==void 0)){if(f!==c-1)throw new RangeError("Gaussian spherical harmonic degrees must be consecutive");l.push(...d.map(u=>i(u,"VEC3",Yi))),f=c}}return{rotation:n,scale:s,opacity:o,harmonics:l,degree:f,colorSpace:a.colorSpace}}function Ab(e,t,r){let a=e.indices===void 0?null:r(e.indices,"SCALAR",wb,!1,"indices");return{length:a?.count??t.count,get:s=>{let o=a?.get(s)??s;if(o>=t.count)throw new RangeError("glTF index is outside its primitive");return o}}}function Rb(e,{length:t,get:r}){if(e===4&&t%3)throw new RangeError("glTF TRIANGLES need groups of three indices");if(t<3||t>(e===4?75e4:250002))throw new RangeError("glTF triangle primitive exceeds the native mesh budget");if(e===4)return Uint32Array.from({length:t},(i,n)=>r(n));let a=new Uint32Array((t-2)*3);for(let i=0;i<t-2;i++){let n=e===6?0:i,s=i+1;a.set(i%2&&e===5?[r(s),r(n),r(i+2)]:[r(n),r(s),r(i+2)],i*3)}return a}function x_(e){let t=[0,4,8].map(d=>{let u=e.slice(d,d+3),m=Math.hypot(...u);if(!(m>0)||!Number.isFinite(m))throw new RangeError("Invalid Gaussian glTF node scale");return u.map(g=>g/m)}),[[r,a,i],[n,s,o],[l,f,c]]=t;if(Math.abs(r*(s*c-o*f)-a*(n*c-o*l)+i*(n*f-s*l)-1)>.001)throw new RangeError("Gaussian glTF node transform needs orthogonal axes and positive orientation");return t}function y_(e,t,r,a,i,n,s,o){let l=[0,1,2].map(p=>s.scale.get(o,p)),f=[0,1,2,3].map(p=>s.rotation.get(o,p)),c=Math.hypot(...f),d=s.opacity.get(o);if(l.some(p=>p<0)||Math.abs(c-1)>.02||d<0||d>1)throw new RangeError("Invalid Gaussian glTF scale, rotation, or opacity");let u=n(a,i({scale:l,rotation:f.map(p=>p/c)})),m=(p,v)=>u[p]*u[v]+u[p+4]*u[v+4]+u[p+8]*u[v+8],g=Vf(a,r.get(o,0),r.get(o,1),r.get(o,2));if(e.set([...g,d,m(0,0),m(0,1),m(0,2),0,m(1,1),m(1,2),m(2,2)],t),!e.subarray(t,t+11).every(Number.isFinite))throw new RangeError("Gaussian glTF geometry exceeds float storage")}var $f=e=>Math.round(255*Qc(e)),__=Array.from({length:256},(e,t)=>t<=10?t/(255*12.92):((t/255+.055)/1.055)**2.4),w_=e=>e.reduce((t,r)=>t*256+$f(r),0);async function Sb(e,t){if(typeof createImageBitmap>"u"||typeof OffscreenCanvas>"u")throw new TypeError("Textured Gaussian glTF needs an RGBA image decoder");let r=await createImageBitmap(new Blob([e],{type:t}),{colorSpaceConversion:"none"});try{if(r.width>2048||r.height>2048)throw new RangeError("glTF image exceeds the native mesh texture limit");let a=new OffscreenCanvas(r.width,r.height).getContext("2d");a.drawImage(r,0,0);let{width:i,height:n,data:s}=a.getImageData(0,0,r.width,r.height);return{width:i,height:n,pixels:s}}finally{r.close()}}async function k_(e,t,r,a,i,n){if(!n.has(a)){let{pixels:s,mime:o}=e.embeddedImage({json:t,bin:r},a),l=await i(s,o);if(!(l?.pixels instanceof Uint8Array||l?.pixels instanceof Uint8ClampedArray)||l.pixels.length!==l.width*l.height*4)throw new TypeError("glTF image decoder must return RGBA8 pixels");n.set(a,l)}return n.get(a)}async function T_(e,t,r,a){let i=e?.extras?.inkStudioScanMaterial;if(i===void 0)return null;if(i?.version!==1||!t)throw new TypeError("Relightable scan material needs its registered diffuse map");let n=e.pbrMetallicRoughness,s=n.baseColorTexture.texCoord??0;if(n.baseColorTexture.extensions?.KHR_texture_transform)throw new TypeError("Relightable scan map coordinates must be registered");async function o(d){if((d.texCoord??0)!==s||d.extensions?.KHR_texture_transform)throw new TypeError("Relightable scan maps must share their UV set");let u=await a(d.index);if(u.width!==t.width||u.height!==t.height)throw new RangeError("Relightable scan maps must have matching dimensions");return Uint8Array.from(u.pixels)}let l,f=n.roughnessFactor??1;if(!Number.isFinite(f)||f<0||f>1)throw new RangeError("Invalid scan roughness");if(n.metallicRoughnessTexture){let d=await o(n.metallicRoughnessTexture),u=f;f=Uint8Array.from({length:t.width*t.height},(m,g)=>Math.round(d[g*4+1]*u))}if(e.normalTexture){l=await o(e.normalTexture);let d=e.normalTexture.scale??1;if(!Number.isFinite(d))throw new RangeError("Invalid scan normal scale");if(d!==1)for(let u=0;u<l.length;u+=4){let m=[(l[u]-128)*d,(l[u+1]-128)*d,l[u+2]-128],g=Math.hypot(...m);if(g)for(let p=0;p<3;p++)l[u+p]=128+Math.round(127*m[p]/g)}}let c={};if(i.captured!==void 0){if(!["orthographic","perspective"].includes(i.projection))throw new TypeError("Relightable scan capture needs a projection");c={sourceView:i.projection==="perspective"?[...r.slice(12,15),1]:[...r.slice(8,11),0],angles:i.angles,pixels:await o(i.captured)}}return{normal:l,roughness:f,scan:c,mipmaps:i.daylight??{ambient:.48,specular:.46}}}async function Fb(e,t,r,a,i,n,s,o,l,f){let c=a.material===void 0?"gltf-material-default":"gltf-material-"+a.material,d=e.authoring.assetTextures,u=d.baseColor(t,a),m=w_(u.factor.map(ns)),g=new Float32Array(n*2);if(u.alphaMode==="BLEND")throw new TypeError("Gaussian glTF native mesh materials support OPAQUE and MASK");if(u.source===void 0){if(l&&t.materials?.[a.material]?.extras?.inkStudioScanMaterial!==void 0)throw new TypeError("Relightable scan material needs its registered diffuse map");let h={id:c,color:m};return u.alphaMode==="MASK"&&u.opacity<u.alphaCutoff&&(h.texture={width:1,height:1,pixels:new Uint8Array(4)}),{uvs:g,material:h}}let p=i(u.index,"VEC2",[5121,5123,5126],!0,"base color TEXCOORD");if(p.count!==n)throw new RangeError("glTF TEXCOORD count differs from POSITION");let[v,x]=[Math.sin(u.rotation),Math.cos(u.rotation)];for(let h=0;h<n;h++){let E=[p.get(h,0)*u.scale[0],p.get(h,1)*u.scale[1]];g.set([Qc(E[0]*x-E[1]*v+u.offset[0]),Qc(E[0]*v+E[1]*x+u.offset[1])],h*2)}let b=h=>k_(d,t,r,h,s,o),y=await b(u.source),{width:_,height:A,pixels:w}=y,k=l&&await T_(t.materials?.[a.material],y,f,h=>b(t.textures?.[h]?.source)),T=Uint8Array.from(w),R=u.factor.some(h=>h!==1);for(let h=0;h<T.length;h+=4){if(R)for(let E=0;E<3;E++)T[h+E]=$f(ns(__[T[h+E]]*u.factor[E]));T[h+3]=u.alphaMode==="OPAQUE"||T[h+3]/255*u.opacity>=u.alphaCutoff?255:0}return{uvs:g,material:{id:c,texture:{width:_,height:A,pixels:T},...k}}}function E_(e,t,r,a,i){if(!r)return null;let n=r.inverseBindMatrices===void 0?null:a(r.inverseBindMatrices,"MAT4",Yi,!1,"inverse bind matrices");if(n&&n.count!==t.joints.length)throw new RangeError("Each glTF joint needs one inverse bind matrix");let{compose:s,inverse:o}=e.sceneGraph,l=o(i),f=e.authoring.gltfAssetRevisions.affineFrame;return{matrices:t.joints.flatMap((d,u)=>{let m=n?s(d,f(Array.from({length:16},(v,x)=>n.get(u,x)))):d,{matrix:g,position:p}=s(i,s(m,l));return[...g,...p]}),influences(d,u){let m=d.attributes,g=a(m.JOINTS_0,"VEC4",[5121,5123],!1,"JOINTS_0"),p=a(m.WEIGHTS_0,"VEC4",[5121,5123,5126],!0,"WEIGHTS_0");if(g.count!==u||p.count!==u||m.JOINTS_1!==void 0||m.WEIGHTS_1!==void 0)throw new RangeError("Asset part skinning needs up to four glTF influences per vertex");return Array.from({length:u},(v,x)=>Array.from({length:4},(b,y)=>{let _=g.get(x,y);if(_>=t.joints.length)throw new RangeError("glTF skin influence references an unknown joint");return[_,p.get(x,y)]}))}}}async function zb(e,t,r,{toolkit:a,decodeImage:i=Sb}={}){let n=a?.KIT??a;if(!n?.authoring?.assetRevisions||!n.sceneMeshes)throw new TypeError("Asset parts need an Ink Studio KIT");let s=n.authoring.gltfAssets.create(e),o=s.assetRevision(),l=n.authoring.assetRevisions.resolve(t,r,o),f=o.part(l.part),{document:c,binary:d}=s.snapshot();kb(c);let u=c.nodes[f.node],m=c.meshes[u.mesh];if(m.primitives.some(M=>M.targets?.length||M.extensions?.[ii]||![4,5,6].includes(M.mode??4)))throw new TypeError("Scene asset placement needs triangle primitives without morph targets");let g=Eb(c,d),p=new Map,v=Tb(c),x=n.M.det(l.transform.matrix)<0,{matrix:b,position:y}=l.transform,_=[b[0],b[3],b[6],0,b[1],b[4],b[7],0,b[2],b[5],b[8],0,...y,1],A=[],w=[],k=[],T=[],R=[],h=[],E=E_(n,f,c.skins?.[u.skin],g,l.transform),F=new Map,B=c.extensionsUsed?.includes("KHR_mesh_quantization")?[5120,5121,5122,5123,5126]:Yi;for(let[M,S]of m.primitives.entries()){let I=g(S.attributes?.POSITION,"VEC3",B,void 0,"POSITION"),D=Rb(S.mode??4,Ab(S,I,g));if(A.length/3+I.count>75e4||w.length+D.length>75e4)throw new RangeError("Asset part exceeds the native mesh geometry budget");let L=f.slots[M]??null,{uvs:P,material:j}=await Fb(n,c,d,S,g,I.count,i,p,v,_);if(!F.has(L)){let O=L;if(O===null){let q=0;do O="asset-default-"+q++;while(f.materials.includes(O))}F.set(L,R.length),R.push({...j,id:O})}if(E)for(let O of E.influences(S,I.count))h.push(O);let U=A.length/3;for(let O=0;O<I.count;O++)A.push(...Vf(_,I.get(O,0),I.get(O,1),I.get(O,2))),k.push(P[O*2],P[O*2+1]);for(let O=0;O<D.length;O+=3)w.push(D[O]+U,D[O+(x?2:1)]+U,D[O+(x?1:2)]+U),T.push(F.get(L))}let z=n.sceneMeshes.create({id:"asset-part/"+t,objectId:t,partId:l.part,positions:A,uvs:k,indices:w,faceMaterials:T,materials:R});return E&&n.sceneMeshes.skin(z,h).pose(E.matrices),{part:l,meshes:[z]}}async function Mb(e,{toolkit:t,scene:r,clip:a,time:i=0,maxSplats:n=Wf,decodeImage:s=Sb}={}){let o=t?.KIT??t;if(!o?.authoring?.gltfAssets||!o.sceneMeshes)throw new TypeError("Gaussian glTF import needs an Ink Studio KIT");if(e instanceof Uint8Array||e instanceof ArrayBuffer){let{json:q,bins:W}=o.mesh.glbParts(e);e={document:q,binary:W[0]}}let l=o.authoring.gltfAssets.create(e),{document:f,binary:c}=l.snapshot(),d=Tb(f);if(!d&&!b_(f))throw new TypeError("No KHR_gaussian_splatting primitive in glTF");if(kb(f),!is(n)||n<1||n>Wf)throw new RangeError("Invalid Gaussian glTF splat limit");let u=Eb(f,c),m=[],g=l.sample(i,{clip:a,scene:r}),p=0,v=0;for(let q of g){if(q.mesh===void 0)continue;let W=f.meshes[q.mesh];for(let[Y,K]of W.primitives.entries()){let ae=Object.hasOwn(K.extensions??{},ii),te=K.mode??4;if(!ae&&![4,5,6].includes(te))continue;if(q.skin!==void 0||K.targets?.length)throw new TypeError("Gaussian glTF scene import needs rigid primitives");let pe=f.extensionsUsed?.includes("KHR_mesh_quantization")?[5120,5121,5122,5123,5126]:Yi,oe=u(K.attributes?.POSITION,"VEC3",pe,void 0,"POSITION"),$=Ab(K,oe,u),ne="gltf-node-"+q.id,J={id:ne+"/primitive-"+Y,object:ne,node:q.id,nodeName:q.name??null,mesh:q.mesh,meshName:W.name??null,primitive:Y,kind:ae?"gaussian":"mesh",matrix:q.world},X=ae&&g_(K,u,oe);if(X){if(p+=$.length,p>n)throw new RangeError("Gaussian glTF scene exceeds the splat limit");v=Math.max(v,X.degree)}m.push({detail:J,ellipse:X,part:K,point:oe,indices:$,mode:te})}}if(!p&&(!d||!m.length))throw new RangeError("The selected glTF scene has no Gaussian points");let x=new Float32Array(p*16),b=new Float32Array(p*3),y=(v+1)**2-1,_=new Float32Array(p*y*3),A=m.some(q=>q.ellipse?.colorSpace===qf[1])?new Uint8Array(p):void 0,w=new Uint32Array(p),k=new Uint32Array(p),T=[null],R=[null],h=d&&new Float32Array(p*3),E=[],F=[],B=new Map,{trs:z,mul:M}=o.mesh.gltfTransforms,S=new Map,I=[1/0,1/0,1/0],D=[-1/0,-1/0,-1/0];function L(q,W=[0,0,0]){for(let Y=0;Y<3;Y++)I[Y]=Math.min(I[Y],q[Y]-W[Y]),D[Y]=Math.max(D[Y],q[Y]+W[Y])}let P=0;for(let{detail:q,ellipse:W,part:Y,point:K,indices:ae,mode:te}of m){let{matrix:pe,id:oe,object:$}=q;if(!W){let ge=Rb(te,ae),xe=new Float32Array(K.count*3);for(let Fe=0;Fe<K.count;Fe++){let Re=Vf(pe,K.get(Fe,0),K.get(Fe,1),K.get(Fe,2));xe.set(Re,Fe*3),L(Re)}let{uvs:ye,material:Te}=await Fb(o,f,c,Y,u,K.count,s,B,d,pe);E.push(o.sceneMeshes.create({id:oe,objectId:$,partId:oe,positions:xe,uvs:ye,indices:ge,materials:[Te]})),F.push({...q,material:Te.id,materialName:f.materials?.[Y.material]?.name??null,triangles:ge.length/3,...Te.scan&&{relightable:!0,capturedAppearance:!!Te.scan.pixels}});continue}let ne=P,G=S.get($)??T.length,J=R.length;S.has($)||(S.set($,G),T.push($)),R.push({entity:$,part:oe});let X=x_(pe),re=Yc(X,W.degree),V=d&&Y.attributes.NORMAL!==void 0&&u(Y.attributes.NORMAL,"VEC3",Yi,!1,"NORMAL");if(V&&V.count!==K.count)throw new RangeError("Scan normals must match POSITION");let Z=V&&[0,4,8].map(ge=>1/Math.hypot(...pe.slice(ge,ge+3))),H=W.harmonics.length-1,Q=new Float64Array(H),Se=W.colorSpace===qf[1];for(let ge=0;ge<ae.length;ge++,P++){let xe=ae.get(ge),ye=P*16;if(y_(x,ye,K,pe,z,M,W,xe),V){let Fe=[0,1,2].map(Oe=>X.reduce((je,de,Ue)=>je+de[Oe]*V.get(xe,Ue)*Z[Ue],0)),Re=Math.hypot(...Fe);Re&&h.set(Fe.map(Oe=>Oe/Re),P*3)}L(x.subarray(ye,ye+3),[4,8,10].map(Fe=>3*Math.sqrt(x[ye+Fe]))),w[P]=G,k[P]=J,Se&&(A[P]=1);let Te=0;for(let Fe=0;Fe<3;Fe++){let Re=b[P*3+Fe]=W.harmonics[0].get(xe,Fe),Oe=Qc(.5+.28209479177387814*Re);Te|=$f(Se?ns(Oe):Oe)<<Fe*8;for(let je=0;je<H;je++)Q[je]=W.harmonics[je+1].get(xe,Fe);for(let je=0;je<H;je++)_[(P*y+je)*3+Fe]=re?re[je].reduce((de,Ue,Ce)=>de+Ue*Q[Ce],0):Q[je]}x[ye+7]=Te}F.push({...q,firstSplat:ne,splats:P-ne,degree:W.degree,colorSpace:W.colorSpace})}let j=I.map((q,W)=>(q+D[W])/2),U=Math.max(...D.map((q,W)=>q-I[W]),1e-4),O=[1054752,3360082,7308688,12373456,16054517];return{count:p,data:x,meshes:E,...d&&{scanSurface:!0},...p&&{gaussianCloud:!0,gaussianSort:"cameraDistance",gaussianHarmonics:{count:p,degree:v,dc:b,sh:_,linear:A,up:"y",colorMode:"rgb"},gaussianAppearanceDelta:Lf,gaussianHarmonicRotation:Yc},gltfParts:{...p&&{extension:ii},...d&&{scanSurface:!0},scene:r??f.scene??(f.scenes?.length?0:null),...a!==void 0&&{clip:a,time:i},parts:F},renderMetadata:{objectIds:w,objects:T,targetIds:k,targets:R,...h&&{normals:h}},seed:1,detail:14,radius:U,moving:new Int32Array,back:new Int32Array,pal:O,palName:"Gaussian glTF",bg:[16,24,32],dither:0,fog:{c:0,start:1,max:0},outline:{c:0,edge:0},cam:{target:j,yaw:.18,pitch:.1,dist:U*2.05,sway:0}}}var os=(e,t,r)=>Number.isFinite(e)&&e>=t&&e<=r,Pb=e=>typeof e=="string"&&/^[A-Za-z0-9_-]{1,48}$/.test(e),A_=e=>Number.isFinite(e)?Math.min(1,10**(e/20)):0;function Kf(e,{fftSize:t=2048,bands:r={low:[35,180],mid:[180,2200],high:[2200,12e3]}}={}){if(!e?.createAnalyser||!e.destination||!Number.isInteger(t)||t<32||t>32768||t&t-1)throw new TypeError("A Web Audio context and power-of-two FFT size are required");if(!r||typeof r!="object"||Object.keys(r).length>16)throw new TypeError("Expected up to 16 frequency bands");let a=Object.entries(r).map(([p,v])=>{if(!Pb(p)||p==="rms"||p==="peak"||!Array.isArray(v)||v.length!==2||!os(v[0],0,v[1])||!Number.isFinite(v[1])||v[1]===v[0])throw new TypeError("Audio bands require ascending frequency bounds");return[p,Math.ceil(v[0]*t/e.sampleRate),Math.ceil(v[1]*t/e.sampleRate)]}),i=new Map,n=new Set,s=new Map,o=!1,l=e.createGain();l.gain.value=0,l.connect(e.destination);function f(p){if(o||!i.has(p))throw new Error("Unknown or disposed audio bus "+p);return i.get(p)}function c(p,{gain:v=1,pan:x=0}={}){if(o||!Pb(p)||i.has(p)||i.size>=32||!os(v,0,4)||!os(x,-1,1))throw new TypeError("Invalid live audio bus");let b=e.createGain(),y=e.createStereoPanner(),_=e.createAnalyser();b.gain.value=v,y.pan.value=x,_.fftSize=t,_.smoothingTimeConstant=.6,b.connect(y).connect(_);let A=e.createGain();A.gain.value=0,_.connect(A).connect(e.destination),i.set(p,{input:b,panner:y,analyser:_,keep:A,wave:new Float32Array(t),spectrum:new Float32Array(_.frequencyBinCount)})}c("main"),f("main").analyser.connect(l);function d(p,v,x,b){if(!os(v,x,b))throw new RangeError("Audio control is outside its range");p.setTargetAtTime(v,e.currentTime,.015)}function u(p,v,x=new Set){return p===v?!0:x.has(p)?!1:(x.add(p),[...s.values()].some(b=>b.from===p&&u(b.to,v,x)))}function m(p,v){let{input:x}=f(p);if(!v?.connect||v.context!==e)throw new TypeError("Source must belong to the router AudioContext");if([...n].some(y=>y.source===v&&y.input===x))throw new Error("Audio source is already attached to this bus");v.connect(x);let b={source:v,input:x};return n.add(b),()=>{n.delete(b)&&v.disconnect(x)}}function g(p){let{analyser:v,wave:x,spectrum:b}=f(p);v.getFloatTimeDomainData(x),v.getFloatFrequencyData(b);let y=0,_=0;for(let w of x)y=Math.max(y,Math.abs(w)),_+=w*w;let A=Object.fromEntries(a.map(([w,k,T])=>{let R=-1/0;for(let h=k;h<Math.min(T,b.length);h++)R=Math.max(R,b[h]);return[w,A_(R)]}));return{rms:Math.sqrt(_/x.length),peak:y,bands:A}}return{addBus:c,attach:m,input(p){return f(p).input},tap(p,v){let{analyser:x}=f(p);if(!v?.connect||v.context!==e)throw new TypeError("Tap must belong to the router AudioContext");x.connect(v);let b=!0;return()=>{b&&(b=!1,o||x.disconnect(v))}},send(p,v,x=1){let b=f(p),y=f(v),_=JSON.stringify([p,v]);if(!os(x,0,4))throw new RangeError("Audio send gain is outside its range");if(u(v,p))throw new Error("Audio send would create a feedback cycle");if(s.has(_)){d(s.get(_).node.gain,x,0,4);return}let A=e.createGain();A.gain.value=x,b.analyser.connect(A).connect(y.input),s.set(_,{from:p,to:v,node:A})},removeSend(p,v){let x=JSON.stringify([p,v]),b=s.get(x);b&&(f(p).analyser.disconnect(b.node),b.node.disconnect(),s.delete(x))},setGain(p,v){d(f(p).input.gain,v,0,4)},setPan(p,v){d(f(p).panner.pan,v,-1,1)},setMonitor(p){f("main"),d(l.gain,p,0,1)},read:g,waveform(p){let{analyser:v,wave:x}=f(p);return v.getFloatTimeDomainData(x),x.slice()},capture(p,v=["main"],x){if(typeof p?.write!="function"||!Array.isArray(v)||!v.length||v.length*(a.length+2)>128||new Set(v).size!==v.length)throw new RangeError("Audio capture needs a recorder and up to 128 unique channels");let b=v.flatMap(y=>{let{rms:_,peak:A,bands:w}=g(y);return Object.entries({...w,rms:_,peak:A}).map(([k,T])=>({channel:"audio:"+y+":"+k,value:T}))});return p.write(b,x)},dispose(){if(!o){for(let{source:p,input:v}of n)p.disconnect(v);for(let{node:p}of s.values())p.disconnect();for(let p of i.values())for(let v of[p.input,p.panner,p.analyser,p.keep])v.disconnect();n.clear(),s.clear(),i.clear(),l.disconnect(),o=!0}}}}var el=(e,t)=>(e%t+t)%t,Xf=e=>Math.round(e),R_=[24,25,29.97002997002997,30],Hf=[24e3/1001,24,25,3e4/1001,30],rn=(e,t,r)=>Number.isInteger(e)&&e>=t&&e<=r;function Ji({hours:e,minutes:t,seconds:r,frames:a,fps:i,drop:n=!1}){if(!Hf.includes(i)||typeof n!="boolean"||n&&i!==3e4/1001||!rn(e,0,23)||!rn(t,0,59)||!rn(r,0,59)||!rn(a,0,Xf(i)-1)||n&&t%10!==0&&r===0&&a<2)throw new RangeError("Invalid SMPTE timecode or frame rate");let s=e*60+t,o=(s*60+r)*Xf(i)+a-(n?2*(s-Math.floor(s/10)):0),l=[e,t,r,a].map(f=>String(f).padStart(2,"0"));return{hours:e,minutes:t,seconds:r,frames:a,fps:i,drop:n,frame:o,time:o/i,label:l.slice(0,3).join(":")+(n?";":":")+l[3]}}function tl(e,{fps:t,drop:r=!1}){if(!Number.isSafeInteger(e)||!Hf.includes(t)||typeof r!="boolean"||r&&t!==3e4/1001)throw new RangeError("Invalid timecode frame or frame rate");let a=Xf(t),i=el(e,86400*a-(r?2592:0));if(r){let s=i%17982;i+=18*Math.floor(i/17982)+2*Math.max(0,Math.floor((s-2)/1798))}let n=Math.floor(i/a);return Ji({hours:Math.floor(n/3600),minutes:Math.floor(n/60)%60,seconds:n%60,frames:i%a,fps:t,drop:r})}function Yf(){let e=0,t=-1,r=0,a=new Uint8Array(8),i=()=>{e=0,t=-1,r=0},n=(s,o,l,f)=>{let c=s>>>5;try{return Ji({hours:s&31,minutes:o,seconds:l,frames:f,fps:R_[c],drop:c===2})}catch{return null}};return{reset:i,push(s){if(s?.length===10&&s[0]===240&&s[1]===127&&s[3]===1&&s[4]===1&&s[9]===247&&Array.from(s).slice(2,9).every(c=>rn(c,0,127))){i();let c=n(s[5],s[6],s[7],s[8]);return c&&{...c,source:"MTC",direction:0}}if(s?.length!==2||s[0]!==241||!rn(s[1],0,127))return null;let o=s[1]>>4;if(t<0||o!==el(t+e,8)){if(i(),o!==0&&o!==7)return null;e=o===0?1:-1}if(a[o]=s[1]&15,t=o,++r<8)return null;let l=e;if(i(),a[1]>1||a[3]>3||a[5]>3||a[7]>7)return null;let f=n(a[6]+16*a[7],a[4]+16*a[5],a[2]+16*a[3],a[0]+16*a[1]);return f&&{...tl(f.frame+l*2,f),source:"MTC",direction:l,encodedLabel:f.label}}}}function Jf({timeout:e=.5}={}){if(!Number.isFinite(e)||e<=0)throw new RangeError("Clock timeout must be positive");let t=0,r=null,a=null,i=null,n=!1,s=-1/0;return{push(o,l){if(!(!Number.isFinite(l)||l<s)){switch(o?.[0]){case 248:{if(o.length!==1)return;let f=r===null?0:l-r;f>=60/(400*24)&&f<=60/480?i=i===null?f:i*.86+f*.14:r!==null&&f>e&&(i=null),r=l,n&&(a!==null&&t++,a=l);break}case 250:case 251:case 252:if(o.length!==1)return;o[0]===250&&(t=0),n=o[0]!==252,a=null;break;case 242:if(o.length!==3||!rn(o[1],0,127)||!rn(o[2],0,127))return;t=(o[1]+128*o[2])*6,a=null;break;default:return}s=l}},sample(o){if(!Number.isFinite(o))throw new TypeError("MIDI clock needs a finite time");let l=i!==null&&r!==null&&o-r<=e,f=n&&l&&a!==null?Math.min(1,Math.max(0,(o-a)/i)):0,c=(t+f)/24;return{source:"MIDI Clock",playing:n,locked:l,beat:c,phase:el(c,1),bpm:i===null?null:60/(24*i)}}}}function Zf(e,t=Date.now(),{timeout:r=500}={}){let{bpm:a,beat:i,sentAt:n,playing:s,peers:o}=e??{};if(![a,i,n,t,r].every(Number.isFinite)||a<20||a>400||!rn(o,0,65535)||typeof s!="boolean"||r<=0)return null;let l=Math.max(0,t-n),f=l<=r,c=i+Math.min(l,r)*a/6e4;return{source:"Ableton Link",beat:c,phase:el(c,1),bpm:a,peers:o,playing:s,locked:f}}function Qf({sampleRate:e,fps:t=30,threshold:r=.08}={}){if(!Hf.includes(t)||!Number.isFinite(e)||e<8e3||e>384e3||!Number.isFinite(r)||r<=0||r>=1)throw new RangeError("Invalid LTC sample rate, frame rate or threshold");let a=e/(80*t),i=new Uint8Array(80),n=0,s=null,o=0,l=!1,f=0,c=0,d=0;function u(m){if(i[c]=m,c=(c+1)%80,f=Math.min(80,f+1),d=(d<<1|m)&65535,f<80||d!==16381)return null;function g(x,b){let y=0;for(let _=0;_<b;_++)y|=i[(c+x+_)%80]<<_;return y}let p=[0,16,32,48].map(x=>g(x,4));if(p.some(x=>x>9))return null;let v=!!g(10,1);try{return{...Ji({frames:p[0]+10*g(8,2),seconds:p[1]+10*g(24,3),minutes:p[2]+10*g(40,3),hours:p[3]+10*g(56,2),fps:t,drop:v}),source:"LTC",sample:n,receivedTime:n/e}}catch{return null}}return{push(m){let g=[];for(let p of m){let v=p>=r?1:p<=-r?-1:o;if(v!==o){if(s!==null){let x=(n-s)/a,b;x>=.28&&x<.74?(l&&(b=u(1)),l=!l):x>=.74&&x<=1.28&&!l?b=u(0):(l=!1,f=0,d=0),b&&g.push(b)}o=v,s=n}n++}return g},reset(){n=0,s=null,o=0,l=!1,f=0,c=0,d=0}}}var S_=[[0,0],[1,0],[1,1],[0,1]],ss=(e,t,r)=>Number.isFinite(e)&&e>=t&&e<=r,F_=(e,t,r)=>(t[0]-e[0])*(r[1]-t[1])-(t[1]-e[1])*(r[0]-t[0]);function rl(e){if(!Array.isArray(e)||e.length!==4||!e.every(r=>Array.isArray(r)&&r.length===2&&r.every(a=>ss(a,-2,3)))||e.some((r,a)=>F_(r,e[(a+1)%4],e[(a+2)%4])<1e-5))throw new RangeError("Projection needs four convex corners in top-left, top-right, bottom-right, bottom-left order");let t=e.flatMap(([r,a],i)=>{let[n,s]=S_[i];return[[r,a,1,0,0,0,-r*n,-a*n,n],[0,0,0,r,a,1,-r*s,-a*s,s]]});for(let r=0;r<8;r++){let a=r;for(let n=r+1;n<8;n++)Math.abs(t[n][r])>Math.abs(t[a][r])&&(a=n);[t[r],t[a]]=[t[a],t[r]];let i=t[r][r];if(Math.abs(i)<1e-10)throw new RangeError("Projection corners are degenerate");for(let n=r;n<=8;n++)t[r][n]/=i;for(let n=0;n<8;n++){if(n===r)continue;let s=t[n][r];for(let o=r;o<=8;o++)t[n][o]-=s*t[r][o]}}return[...t.map(r=>r[8]),1]}function ed(e,[t,r]){let a=e[6]*t+e[7]*r+e[8];return[(e[0]*t+e[1]*r+e[2])/a,(e[3]*t+e[4]*r+e[5])/a]}function Cb(e){if(!Array.isArray(e)||e.length>32)throw new RangeError("Projection takes up to 32 surfaces");let t=new Set;return e.map(({id:r,source:a,corners:i,crop:n=[0,0,1,1],edges:s=[0,0,0,0],gain:o=1,gamma:l=1})=>{if(typeof r!="string"||!r||t.has(r)||typeof a!="string"||!a||!Array.isArray(n)||n.length!==4||!n.every(c=>ss(c,0,1))||n[2]<=n[0]||n[3]<=n[1]||!Array.isArray(s)||s.length!==4||!s.every(c=>ss(c,0,1))||!ss(o,0,2)||!ss(l,.2,5))throw new TypeError("Invalid projection surface parameters");t.add(r);let f=rl(i);return{id:r,source:a,corners:i.map(c=>[...c]),crop:[...n],edges:[...s],gain:o,gamma:l,homography:f}})}var z_=`#version 300 es
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}`,M_=`#version 300 es
precision highp float;
uniform sampler2D image;
uniform vec3 rowX, rowY, rowW;
uniform vec2 resolution;
uniform vec4 crop, edges;
uniform float gain, gamma;
out vec4 color;
float edge(float distance, float width) {
  return width > 0.0 ? clamp(distance / width, 0.0, 1.0) : 1.0;
}
void main() {
  vec3 outputPoint = vec3(gl_FragCoord.x / resolution.x, 1.0 - gl_FragCoord.y / resolution.y, 1.0);
  float denominator = dot(rowW, outputPoint);
  if (abs(denominator) < 1e-5) discard;
  vec2 uv = vec2(dot(rowX, outputPoint), dot(rowY, outputPoint)) / denominator;
  if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) discard;
  float blend = edge(uv.x, edges.x) * edge(uv.y, edges.y) *
    edge(1.0 - uv.x, edges.z) * edge(1.0 - uv.y, edges.w);
  vec4 sampleColor = texture(image, mix(crop.xy, crop.zw, uv));
  color = vec4(sampleColor.rgb * (gain * pow(blend, gamma) * sampleColor.a), 1.0);
}`;function td(e,t=[]){let r=Cb(t),a=e?.getContext?.("webgl2",{alpha:!1,antialias:!1,preserveDrawingBuffer:!0});if(!a)throw new Error("Projection mapping requires a WebGL 2 canvas");let i=new Map,n=[],s=a.createProgram();try{for(let[d,u]of[[a.VERTEX_SHADER,z_],[a.FRAGMENT_SHADER,M_]]){let m=a.createShader(d);if(n.push(m),a.shaderSource(m,u),a.compileShader(m),!a.getShaderParameter(m,a.COMPILE_STATUS))throw new Error(a.getShaderInfoLog(m));a.attachShader(s,m)}if(a.linkProgram(s),!a.getProgramParameter(s,a.LINK_STATUS))throw new Error(a.getProgramInfoLog(s))}catch(d){throw a.deleteProgram(s),d}finally{n.forEach(d=>a.deleteShader(d))}let o=a.createVertexArray(),l=Object.fromEntries(["image","rowX","rowY","rowW","resolution","crop","edges","gain","gamma"].map(d=>[d,a.getUniformLocation(s,d)])),f=!1;function c(d){if(i.has(d))return i.get(d);let u=a.createTexture();return a.bindTexture(a.TEXTURE_2D,u),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_MIN_FILTER,a.LINEAR),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_MAG_FILTER,a.LINEAR),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_WRAP_S,a.CLAMP_TO_EDGE),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_WRAP_T,a.CLAMP_TO_EDGE),i.set(d,u),u}return{setSurfaces(d){if(f)throw new Error("Projection mapper is disposed");r=Cb(d);let u=new Set(r.map(m=>m.source));for(let[m,g]of i)u.has(m)||(a.deleteTexture(g),i.delete(m))},render(d){if(f)throw new Error("Projection mapper is disposed");let u=new Set;a.viewport(0,0,a.drawingBufferWidth,a.drawingBufferHeight),a.disable(a.BLEND),a.clearColor(0,0,0,1),a.clear(a.COLOR_BUFFER_BIT),a.enable(a.BLEND),a.blendFunc(a.ONE,a.ONE),a.useProgram(s),a.bindVertexArray(o),a.activeTexture(a.TEXTURE0),a.uniform1i(l.image,0),a.uniform2f(l.resolution,a.drawingBufferWidth,a.drawingBufferHeight);for(let m of r){let g=Object.hasOwn(d,m.source)?d[m.source]:null;if(!g||g.readyState!==void 0&&g.readyState<2)continue;a.bindTexture(a.TEXTURE_2D,c(m.source)),u.has(m.source)||(a.texImage2D(a.TEXTURE_2D,0,a.RGBA,a.RGBA,a.UNSIGNED_BYTE,g),u.add(m.source));let p=m.homography;a.uniform3f(l.rowX,p[0],p[1],p[2]),a.uniform3f(l.rowY,p[3],p[4],p[5]),a.uniform3f(l.rowW,p[6],p[7],p[8]),a.uniform4fv(l.crop,m.crop),a.uniform4fv(l.edges,m.edges),a.uniform1f(l.gain,m.gain),a.uniform1f(l.gamma,m.gamma),a.drawArrays(a.TRIANGLES,0,3)}a.disable(a.BLEND)},dispose(){if(!f){f=!0;for(let d of i.values())a.deleteTexture(d);i.clear(),a.deleteVertexArray(o),a.deleteProgram(s)}}}}function rd(e,t){if(!Array.isArray(e)||e.length>512||!t||typeof t!="object")throw new TypeError("Expected a fixture patch and channel levels");let r=new Set,a=new Set,i=new Uint8Array(512);for(let{id:n,address:s,channels:o}of e){if(typeof n!="string"||!n||a.has(n)||!Number.isInteger(s)||s<1||!Array.isArray(o)||!o.length||s+o.length-1>512)throw new RangeError("Invalid DMX fixture address or channel profile");a.add(n);let l=Object.hasOwn(t,n)?t[n]:{};for(let[f,c]of o.entries()){let d=s-1+f;if(typeof c!="string"||!c||r.has(d))throw new Error("Overlapping or invalid DMX fixture patch");r.add(d);let u=Object.hasOwn(l,c)?l[c]:0;if(!Number.isFinite(u)||u<0||u>1)throw new RangeError("DMX levels must be 0\u20131");i[d]=Math.round(u*255)}}return i}async function ad(e="",t=globalThis.fetch){async function r(o,l){let f=await t(e+o,{cache:"no-store",...l});if(!f.headers.get("content-type")?.startsWith("application/json"))throw new Error("Ink show bridge is unavailable");let c=await f.json();if(!f.ok)throw new Error(c.error??"Stage request failed");return c}let{key:a,...i}=await r("/show/session");if(typeof a!="string"||!a)throw new Error("Invalid show session");let n=(o,l)=>r(o,{method:"POST",headers:{"Content-Type":"application/json","X-Ink-Show":a},body:JSON.stringify(l)}),s;return{capabilities:i,read(o){return r("/show/state",{signal:o})},async arm(){({lease:s}=await n("/show/dmx",{action:"arm"}))},dmx(o){return s?n("/show/dmx",{lease:s,channels:Array.from(o)}):Promise.reject(new Error("Arm the configured DMX output first"))},disarm(){return s=void 0,n("/show/dmx",{action:"disarm"})},osc(o,l){return n("/show/osc",{address:o,args:l})}}}var P_="ink-studio/object-texel-edit",C_=["pigment","normal","roughness","metalness","emission"],Db=["ids","face","points","tip","values","scope"],Ib={select:["seed","at","mode"],protect:["ids","locked"],brush:Db,preview:Db,undo:[],redo:[]},Zi=e=>[...e].sort((t,r)=>t-r),D_=(e,t)=>JSON.stringify(e)===JSON.stringify(t),nd=(e,t)=>e&&Object.getPrototypeOf(e)===Object.prototype&&Object.keys(e).every(r=>t.includes(r)),cs=(e,t,r)=>Number.isSafeInteger(e)&&e>=t&&e<=r,al=(e,t)=>e[t]*65536+e[t+1]*256+e[t+2];function Bb(e,t){return{pigment:al(e.rgba,t*4),normal:Array.from(e.normal.subarray(t*4,t*4+3),r=>(r-128)/127),roughness:e.roughness[t]/255,metalness:e.metalness[t]/255,emission:al(e.emission,t*3)}}function I_(e){let{points:t,triangles:r,triangleCells:a}=e,i=new Map,n=new Map;if(!a.length)return i;let s=[1/0,1/0,1/0],o=[-1/0,-1/0,-1/0];for(let m=0;m<t.length;m++){let g=m%3;s[g]=Math.min(s[g],t[m]),o[g]=Math.max(o[g],t[m])}let l=Math.max(...o.map((m,g)=>m-s[g])),f=m=>[0,1,2].map(g=>(t[m*3+g]-s[g])/l),c=(m,g)=>m.reduce((p,v,x)=>p+v*g[x],0),d=(m,g)=>{i.has(m)||i.set(m,new Set),i.get(m).add(g)};for(let m=0;m<a.length;m++){let g=a[m],p=[0,1,2].map(v=>f(r[m*3+v]));for(let v=0;v<3;v++){let x=p[v],b=p[(v+1)%3],y=b.map((E,F)=>E-x[F]),_=Math.hypot(...y);if(_<=1e-8)continue;let A=y.map(E=>E/_),w=Math.sign(A.find(E=>Math.abs(E)>1e-7)),k=A.map(E=>E*w),T=c(x,k),R=x.map((E,F)=>E-T*k[F]),h=[...k,...R].map(E=>Math.round(E*1e7)).join(",");n.has(h)||n.set(h,[]),n.get(h).push({id:g,lo:w>0?T:T-_,hi:w>0?T+_:T})}}let u=0;for(let m of n.values()){if(m.length<2)continue;m.sort((p,v)=>p.lo-v.lo||p.hi-v.hi||p.id-v.id);let g=[];for(let p of m){if(g=g.filter(v=>v.hi-p.lo>1e-8),(u+=g.length)>4e6)throw new RangeError("Object texel cluster exceeds the shared-edge budget");for(let v of g)p.id!==v.id&&(d(p.id,v.id),d(v.id,p.id));g.push(p)}}return i}function B_(e,t){let{hash:r}=e.procedural.data,a=[t.width,t.height,t.resolution,t.points,t.triangles,t.cells,Array.from(t.triangleCells)],i=JSON.stringify(a);for(let n of["rgba","normal","roughness","metalness","emission"])i+=";"+Array.from(t[n]).join(",");return[i.length,r(i),r(i,2654435769)].map(n=>n.toString(36)).join("-")}function Lb(e,{KIT:t,session:r,historyLimit:a=r?.historyLimit??32}={},i){if(!t?.authoring?.document||!t.sceneMeshes?.objectTexelFrame||!cs(a,1,128))throw new TypeError("Object texel editing needs Ink KIT and a history limit from 1 to 128");let n=B_(t,e),s={format:"ink-studio/authoring",version:1,id:"object-texels",seed:1,nextId:1,entities:{},styles:{},environment:{binding:n,selection:[],protected:Zi(i.protected),edits:[]}},o=t.authoring.document(s,{historyLimit:a});function l(k){if(!Array.isArray(k)||k.length>e.cells.length||new Set(k).size!==k.length||!Array.from(k).every(T=>cs(T,0,e.cells.length-1)&&e.cells[T]))throw new RangeError("Choose distinct occupied object texel cell IDs");return k}r!==void 0&&o.restoreSession(r,k=>{let T=k.environment;if(k.id!==s.id||!nd(T,["binding","selection","protected","edits"])||T.binding!==n||!Array.isArray(T.edits)||Object.keys(k.entities).length||Object.keys(k.styles).length)throw new RangeError("Object texel session does not match this bake revision");for(let R of[T.selection,T.protected,T.edits.map(h=>h?.id)])l(R);for(let{id:R,...h}of T.edits)i.validate(h)});let f=()=>o.snapshot().environment,c=()=>({binding:n,revision:o.revision(),selection:f().selection,protected:f().protected,editedCells:f().edits.length,history:o.history()}),d,u,m;function g(){let k=f();return k!==u&&(m=i.edit(k.edits,k.protected),u=k),m}let p=(k,T,R)=>((k/3|0)*e.resolution+R)*e.width+k%3*e.resolution+T,v=k=>Array.isArray(k)&&k.length===2&&Array.from(k).every(T=>cs(T,0,e.resolution-1)),x=(k,T)=>o.transact(k,()=>o.setEnvironment(T));function b({seed:k,at:T,mode:R="pigment"}={}){if(k===void 0==(T===void 0)||!["pigment","surface"].includes(R)||T!==void 0&&(!Array.isArray(T)||T.length!==3||!cs(T[0],0,5)||!v(T.slice(1))))throw new TypeError("Select an object texel cluster by cell ID or [face,x,y]");let h=k??p(...T),E=l([h]),F=new Set(E),B=g(),z=al(B.rgba,h*4);d??(d=I_(e));for(let S=0;S<E.length;S++)for(let I of d.get(E[S])??[])F.has(I)||R==="pigment"&&al(B.rgba,I*4)!==z||(F.add(I),E.push(I));let M=Zi(F);return x("Select texel cluster",{selection:M}),{seed:h,mode:R,selection:M}}function y({ids:k=f().selection,locked:T=!0}={}){if(typeof T!="boolean")throw new TypeError("Use a boolean protection setting");let R=new Set(f().protected);for(let E of l(k))T?R.add(E):R.delete(E);let h=Zi(R);return x(T?"Protect texels":"Unlock texels",{protected:h}),{protected:h}}function _({ids:k,face:T,points:R,tip:h,values:E={},scope:F="selection"}={}){if(!nd(E,C_)||!["selection","all"].includes(F)||k!==void 0&&(T!==void 0||R!==void 0||h!==void 0)||T===void 0&&(R!==void 0||h!==void 0)||!h&&!Object.keys(E).length)throw new TypeError("Paint object texels with channel values, optional face stroke and native brush tip");i.validate(E),ArrayBuffer.isView(E.normal)&&(E={...E,normal:Array.from(E.normal)});let B=new Map;if(T===void 0)for(let O of l(k??f().selection))B.set(O,E);else{if(!cs(T,0,5)||!Array.isArray(R)||!R.length||R.length>4096||!Array.from(R).every(v))throw new RangeError("A texel brush path needs native points on one capture face");let O=h&&t.pixelBrushes.validate(h),q=e.resolution;t.pixelBrushes.stroke(q,q,O?t.pixelBrushes.footprint(O):[[0,0,0]],R,(W,Y)=>{let K=p(T,W%q,W/q|0),ae=O&&(O.settings.swatch.mode==="tint"?O.settings.swatch:O.palette[Y]),te=ae?{pigment:Number.parseInt(ae.color.slice(1),16),...E}:E;B.set(K,te)})}let z=F==="selection"&&new Set(f().selection),M=new Set(f().protected),S=g(),I=[],D=[];for(let O of Zi(B.keys())){let q=e.cells[O]?M.has(O)?"protected":z&&!z.has(O)?"outside-selection":null:"empty";q?D.push({id:O,reason:q}):I.push({id:O,...B.get(O)})}let L=new Map(f().edits.map(O=>[O.id,O])),P=new Map(L);for(let O of I)P.set(O.id,{...P.get(O.id),...O});let j=i.edit([...P.values()],[]),U=[];for(let O of I){let q=Bb(S,O.id),W=Bb(j,O.id);D_(q,W)?L.has(O.id)?P.set(O.id,L.get(O.id)):P.delete(O.id):U.push({id:O.id,before:q,after:W})}return{receipt:{format:P_,version:1,binding:n,revision:o.revision(),changed:U,skipped:D},edits:Zi(P.keys()).map(O=>P.get(O))}}function A(k,T){let{w:R,h,cellAt:E}=t.sceneMeshes.objectTexelFrame(k,T,e),F=new Map,B=new Set(f().selection),z=new Set(f().protected),M=new Uint8Array(R*h);for(let S=0;S<E.length;S++){let I=E[S];I<0||(F.set(I,(F.get(I)??0)+1),B.has(I)&&(M[S]=z.has(I)?2:1))}return{w:R,h,cellAt:E,mask:M,visible:Zi(F.keys()).map(S=>({id:S,pixels:F.get(S)})),hidden:f().selection.filter(S=>!F.has(S))}}function w(k){if(!Object.hasOwn(Ib,k?.op)||!nd(k,["op","revision",...Ib[k.op]]))throw new TypeError("Use an object texel select, protect, brush, preview, undo or redo command");if(k.revision!==void 0&&k.revision!==o.revision())throw new RangeError("Object texel command was authored against a different edit revision");let{op:T,...R}=k;if(T==="select")return b(R);if(T==="protect")return y(R);if(T==="undo"||T==="redo")return{changed:o[T](),...c()};let h=_(R);return T==="brush"&&h.receipt.changed.length&&x("Brush object texels",{edits:h.edits}),{...h.receipt,outputRevision:o.revision()}}return Object.freeze({status:c,bake:g,watch:A,execute:w,apply:k=>t.sceneMeshes.updateObjectTexels(k,g()),exportSession:()=>o.exportSession(),onSessionChange:k=>o.onSessionChange(k)})}var L_=[[[1,0,0],[0,0,-1],[0,-1,0]],[[-1,0,0],[0,0,1],[0,-1,0]],[[0,1,0],[1,0,0],[0,0,1]],[[0,-1,0],[1,0,0],[0,0,-1]],[[0,0,1],[1,0,0],[0,-1,0]],[[0,0,-1],[-1,0,0],[0,-1,0]]],En=(e,t)=>e.map((r,a)=>r-t[a]),An=(e,t)=>e.map((r,a)=>r+t[a]),ca=(e,t)=>e.map(r=>r*t),la=(e,t)=>e[0]*t[0]+e[1]*t[1]+e[2]*t[2],nl=(e,t)=>[e[1]*t[2]-e[2]*t[1],e[2]*t[0]-e[0]*t[2],e[0]*t[1]-e[1]*t[0]],Qi=e=>Number.isInteger(e)&&e>=0&&e<=16777215,fs=new WeakSet,us=new WeakMap;function il(e,t){if(Qi(e)&&(e={pigment:e}),!e||Object.getPrototypeOf(e)!==Object.prototype||Object.keys(e).some(c=>!["pigment","normal","roughness","metalness","emission"].includes(c)))throw new TypeError("Texel materials need pigment, normal, roughness, metalness or emission");let{pigment:r,normal:a,roughness:i,metalness:n,emission:s}=e,o=a===void 0?t:a,l=(Array.isArray(o)||ArrayBuffer.isView(o))&&o.length===3&&Array.from(o).every(Number.isFinite),f=l?Math.hypot(...o):0;if(r!==void 0&&!Qi(r)||s!==void 0&&!Qi(s)||i!==void 0&&(!Number.isFinite(i)||i<0||i>1)||n!==void 0&&(!Number.isFinite(n)||n<0||n>1)||o!==void 0&&(!f||!Number.isFinite(f)))throw new RangeError("Texel material needs RGB24 colors, a nonzero XYZ normal and roughness and metalness in [0,1]");if(t&&r===void 0)throw new TypeError("A baked texel material needs pigment");return{pigment:r,emission:s,metalness:n,roughness:i??(t?.65:void 0),normal:l?Array.from(o,c=>c/f):void 0}}function Ob(e,t,{pigment:r,normal:a,roughness:i,metalness:n,emission:s}){r!==void 0&&e.rgba.set([r>>16,r>>8&255,r&255,255],t*4),a&&e.normal.set([...a.map(o=>128+Math.round(127*o)),255],t*4),i!==void 0&&(e.roughness[t]=Math.round(255*i)),n!==void 0&&(e.metalness[t]=Math.round(255*n)),s!==void 0&&e.emission.set([s>>16,s>>8&255,s&255],t*3)}function jb(e,t){return Nb(e,t,us.get(e))}function Nb(e,t,r){if(!fs.has(e)||!Array.isArray(t)||t.length>e.cells.length)throw new TypeError("Edit a relightable object texel bake with a bounded list of cell edits");if(!t.length)return e;let a={...e,rgba:e.rgba.slice(),normal:e.normal.slice(),roughness:e.roughness.slice(),metalness:e.metalness.slice(),emission:e.emission.slice()},i=new Set;for(let{id:n,...s}of t){if(!Number.isSafeInteger(n)||!e.cells[n]||i.has(n))throw new RangeError("Each texel edit needs a distinct occupied cell ID");if(r?.has(n))throw new RangeError("Texel cell "+n+" is protected");i.add(n),Ob(a,n,il(s))}return fs.add(a),r&&us.set(a,r),a}function Gb(e,t){if(!fs.has(e))throw new TypeError("Open a relightable object texel bake");return Lb(e,t,{edit:(r,a)=>{let i=Nb(e,r);if(!a.length&&!us.has(i))return i;let n={...i};return fs.add(n),us.set(n,new Set(a)),n},validate:r=>il(r),protected:[...us.get(e)??[]]})}function ls(e,t){if(!e.length)return e;let r=[],a=e.at(-1),i=la(a,t);for(let n of e){let s=la(n,t);(s>0&&i<0||s<0&&i>0)&&r.push(An(a,ca(En(n,a),i/(i-s)))),s>=0&&r.push(n),a=n,i=s}return r}function O_(e,t){let r=1/0,a;for(let i of t){let n=nl(e,i.ac),s=la(i.ab,n);if(Math.abs(s)<1e-12)continue;let o=-la(i.a,n)/s;if(o<-1e-8||o>1+1e-8)continue;let l=nl(i.a,i.ab),f=-la(e,l)/s,c=-la(i.ac,l)/s;f<-1e-8||o+f>1+1e-8||c<=0||c>=r||(r=c,a=i)}return a?{surface:a,point:ca(e,r)}:void 0}function Ub(e,{origin:t=[0,0,0],resolution:r=16,paint:a,material:i,fallback:n=2105376}={}){let{points:s,triangles:o}=e??{},l=i!==void 0;if(!s||s.length<9||s.length%3||s.length>12288||!Array.from(s).every(Number.isFinite)||!o?.length||o.length%3||o.length>12288||Array.from(o).some(z=>!Number.isInteger(z)||z<0||z>=s.length/3)||!Array.isArray(t)||t.length!==3||!t.every(Number.isFinite)||!Number.isInteger(r)||r<1||r>64||(l?typeof i!="function"||a!==void 0:typeof a!="function")||!Qi(n)&&typeof n!="function")throw new TypeError("Object texels need a triangle mesh, center, resolution from 1\u201364 and one paint or material sampler");if(o.length*r*r>3145728)throw new RangeError("Object texel capture exceeds the triangle sampling budget");let f=[];for(let z=0;z<s.length;z+=3)f.push(En(Array.from(s.slice(z,z+3)),t));let c=[];for(let z=0;z<o.length;z+=3){let[M,S,I]=Array.from(o.slice(z,z+3),q=>f[q]),D=En(S,M),L=En(I,M),P=nl(D,L),j=Math.hypot(...P);if(j<=1e-12)throw new RangeError("Object texels need non-degenerate triangles");let U=ca(P,1/j),O=la(M,U);if(Math.abs(O)<1e-8)throw new RangeError("The object texel probe must sit away from the mesh planes");c.push({a:M,b:S,c:I,ab:D,ac:L,normal:U,plane:O,index:z/3})}let d=r*r,u=r*2+1,m=Math.max(r*3,l?Math.ceil(c.length/(1024-u+1)):0),g=new Uint8Array(m*u*4),p={points:[],triangles:[]},v=[],x=new Map,b=l&&new Map;function y(z,M){if(!Qi(M))throw new TypeError("Object texel paint must return a packed RGB color");g.set([M>>16,M>>8&255,M&255,255],z*4)}function _(z,M){let S=z[0];for(let I=1;I+1<z.length;I++){let D=z[I],L=z[I+1];if(!(Math.hypot(...nl(En(D,S),En(L,S)))<=1e-12)){if(p.triangles.length>=6e5)throw new RangeError("Object texels exceed the projected triangle budget");for(let P of[S,D,L])p.triangles.push(p.points.length/3),p.points.push(...An(P,t)),v.push(M)}}}let A=z=>z/r*2-1,w=new Map;function k(z){if(l){if(!x.has(z.index)){let S=m*r*2+x.size,I={id:S,triangle:z.index,point:An(ca(An(An(z.a,z.b),z.c),1/3),t),normal:[...z.normal],fallback:!0},D=typeof n=="function"?n(z.index,[...z.normal],{...I,point:[...I.point],normal:[...I.normal]}):n;b.set(S,{location:I,value:il(D,z.normal)}),x.set(z.index,S)}return x.get(z.index)}x.has(z.index)||x.set(z.index,typeof n=="function"?n(z.index,[...z.normal]):n);let M=x.get(z.index);return w.has(M)||w.set(M,m*r*2+w.size),w.get(M)}let T=0;for(let[z,[M,S,I]]of L_.entries()){let D=z%3*r,L=Math.floor(z/3)*r,P=Array(d);for(let O=0;O<r;O++)for(let q=0;q<r;q++){let W=An(M,An(ca(S,A(q+.5)),ca(I,A(O+.5)))),Y=O_(W,c),K=(O+L)*m+q+D;if(!Y){T++;continue}P[O*r+q]=Y;let ae={point:An(Y.point,t),normal:[...Y.surface.normal],triangle:Y.surface.index,face:z,x:q,y:O};if(l){let te=i({...ae,id:K,point:[...ae.point],normal:[...ae.normal]});b.set(K,{location:ae,value:il(te,ae.normal)})}else y(K,a(ae))}let j=Array.from({length:r+1},(O,q)=>En(S,ca(M,A(q)))),U=Array.from({length:r+1},(O,q)=>En(I,ca(M,A(q))));for(let O of c){let q=[O.a,O.b,O.c];for(let ae of[j[0],ca(j[r],-1),U[0],ca(U[r],-1)])q=ls(q,ae);if(q.length<3)continue;let W=q.map(ae=>la(ae,I)/la(ae,M)),Y=q.map(ae=>la(ae,S)/la(ae,M)),K=ae=>Math.max(0,Math.min(r-1,Math.floor((ae+1)*.5*r)));for(let ae=K(Math.min(...W));ae<=K(Math.max(...W));ae++){let te=ls(ls(q,U[ae]),ca(U[ae+1],-1));if(!(te.length<3))for(let pe=K(Math.min(...Y));pe<=K(Math.max(...Y));pe++){let oe=ls(ls(te,j[pe]),ca(j[pe+1],-1));if(oe.length<3)continue;let $=P[ae*r+pe],ne=$&&Math.abs(la($.point,O.normal)-O.plane)<=1e-7*(1+Math.abs(O.plane));_(oe,ne?(ae+L)*m+pe+D:k(O))}}}}let R=Math.max(1,Math.ceil((l?x.size:w.size)/m)),h=r*2+R,E=h===u?g:new Uint8Array(m*h*4);E!==g&&E.set(g);for(let[z,M]of w){if(!Qi(z))throw new TypeError("Object texel fallback must be a packed RGB swatch");E.set([z>>16,z>>8&255,z&255,255],M*4)}let F=v.flatMap(z=>[z%m/(m-1),Math.floor(z/m)/(h-1)]),B={...p,uvs:F,width:m,height:h,rgba:E,missing:T,resolution:r};if(l){let z=m*h,M=Array(z).fill(null);Object.assign(B,{normal:new Uint8Array(z*4),roughness:new Uint8Array(z),metalness:new Uint8Array(z),emission:new Uint8Array(z*3)});for(let[S,{location:I,value:D}]of b){let{point:L,normal:P,...j}=I;M[S]=Object.freeze({...j,id:S,point:Object.freeze(L),normal:Object.freeze(P)}),Ob(B,S,D)}B.cells=Object.freeze(M),B.triangleCells=Uint32Array.from({length:p.triangles.length/3},(S,I)=>v[I*3]),fs.add(B)}return B}var ds=(function(){var e="b9H79Tebbbe8Fv9Gbb9Gvuuuuueu9Giuuub9Geueu9Giuuueuixkbeeeddddillviebeoweuecj:Gdkr;Neqo9TW9T9VV95dbH9F9F939H79T9F9J9H229F9Jt9VV7bb8A9TW79O9V9Wt9F9KW9J9V9KW9wWVtW949c919M9MWVbeY9TW79O9V9Wt9F9KW9J9V9KW69U9KW949c919M9MWVbdE9TW79O9V9Wt9F9KW9J9V9KW69U9KW949tWG91W9U9JWbiL9TW79O9V9Wt9F9KW9J9V9KWS9P2tWV9p9JtblK9TW79O9V9Wt9F9KW9J9V9KWS9P2tWV9r919HtbvL9TW79O9V9Wt9F9KW9J9V9KWS9P2tWVT949WboY9TW79O9V9Wt9F9KW9J9V9KWS9P2tWVJ9V29VVbrl79IV9Rbwq;X8:kdbk:kYi5ud9:du8Jjjjjbcjq9Rgv8Kjjjjbc9:hodnalTmbcuhoaiRbbgrc;WeGc:Ge9hmbarcsGgwce0mbc9:hoalcufadcd4cbawEgDadfgrcKcaawEgqaraq0Egk6mbaicefhxcj;abad9Uc;WFbGcjdadca0EhmaialfgPar9Rgoadfhsavaoadz:jjjjbgzceVhHcbhOdndninaeaO9nmeaPax9RaD6mdamaeaO9RaOamfgoae6EgAcsfglc9WGhCaAcethXaxaDfhiaOaeaoaeao6E9RhQalcl4cifcd4hLazcjdfaAfhKcbhYabaOad2fg8AhEaHh3incbh5dnawTmbaxaYcd4fRbbh5kcbh8Eazcjdfhqinaih8Fdndndndna5a8Ecet4ciGgoc9:fPdebdkaPa8F9RaA6mrazcjdfa8EaA2fa8FaAz:jjjjb8Aa8FaAfhixdkazcjdfa8EaA2fcbaAz:kjjjb8Aa8FhixekaPa8F9RaL6mva8FaLfhidnaCTmbaPai9RcK6mbaocdtc:q:G:cjbfcj:G:cjbawEhaczhrcbhlinargoc9Wfghaqfhrdndndndndndnaaa8Fahco4fRbbalcoG4ciGcdtfydbPDbedvivvvlvkar9cb83bwar9cb83bbxlkarcbaiRbdai8Xbb9c:c:qj:bw9:9c:q;c1:I1e:d9c:b:c:e1z9:gg9cjjjjjz:dg8J9qE86bbaqaofgrcGfcbaicdfa8J9c8N1:NfghRbbag9cjjjjjw:dg8J9qE86bbarcVfcbaha8J9c8M1:NfghRbbag9cjjjjjl:dg8J9qE86bbarc7fcbaha8J9c8L1:NfghRbbag9cjjjjjd:dg8J9qE86bbarctfcbaha8J9c8K1:NfghRbbag9cjjjjje:dg8J9qE86bbarc91fcbaha8J9c8J1:NfghRbbag9cjjjj;ab:dg8J9qE86bbarc4fcbaha8J9cg1:NfghRbbag9cjjjja:dg8J9qE86bbarc93fcbaha8J9ch1:NfghRbbag9cjjjjz:dgg9qE86bbarc94fcbahag9ca1:NfghRbbai8Xbe9c:c:qj:bw9:9c:q;c1:I1e:d9c:b:c:e1z9:gg9cjjjjjz:dg8J9qE86bbarc95fcbaha8J9c8N1:NfgiRbbag9cjjjjjw:dg8J9qE86bbarc96fcbaia8J9c8M1:NfgiRbbag9cjjjjjl:dg8J9qE86bbarc97fcbaia8J9c8L1:NfgiRbbag9cjjjjjd:dg8J9qE86bbarc98fcbaia8J9c8K1:NfgiRbbag9cjjjjje:dg8J9qE86bbarc99fcbaia8J9c8J1:NfgiRbbag9cjjjj;ab:dg8J9qE86bbarc9:fcbaia8J9cg1:NfgiRbbag9cjjjja:dg8J9qE86bbarcufcbaia8J9ch1:NfgiRbbag9cjjjjz:dgg9qE86bbaiag9ca1:NfhixikaraiRblaiRbbghco4g8Ka8KciSg8KE86bbaqaofgrcGfaiclfa8Kfg8KRbbahcl4ciGg8La8LciSg8LE86bbarcVfa8Ka8Lfg8KRbbahcd4ciGg8La8LciSg8LE86bbarc7fa8Ka8Lfg8KRbbahciGghahciSghE86bbarctfa8Kahfg8KRbbaiRbeghco4g8La8LciSg8LE86bbarc91fa8Ka8Lfg8KRbbahcl4ciGg8La8LciSg8LE86bbarc4fa8Ka8Lfg8KRbbahcd4ciGg8La8LciSg8LE86bbarc93fa8Ka8Lfg8KRbbahciGghahciSghE86bbarc94fa8Kahfg8KRbbaiRbdghco4g8La8LciSg8LE86bbarc95fa8Ka8Lfg8KRbbahcl4ciGg8La8LciSg8LE86bbarc96fa8Ka8Lfg8KRbbahcd4ciGg8La8LciSg8LE86bbarc97fa8Ka8Lfg8KRbbahciGghahciSghE86bbarc98fa8KahfghRbbaiRbigico4g8Ka8KciSg8KE86bbarc99faha8KfghRbbaicl4ciGg8Ka8KciSg8KE86bbarc9:faha8KfghRbbaicd4ciGg8Ka8KciSg8KE86bbarcufaha8KfgrRbbaiciGgiaiciSgiE86bbaraifhixdkaraiRbwaiRbbghcl4g8Ka8KcsSg8KE86bbaqaofgrcGfaicwfa8Kfg8KRbbahcsGghahcsSghE86bbarcVfa8KahfghRbbaiRbeg8Kcl4g8La8LcsSg8LE86bbarc7faha8LfghRbba8KcsGg8Ka8KcsSg8KE86bbarctfaha8KfghRbbaiRbdg8Kcl4g8La8LcsSg8LE86bbarc91faha8LfghRbba8KcsGg8Ka8KcsSg8KE86bbarc4faha8KfghRbbaiRbig8Kcl4g8La8LcsSg8LE86bbarc93faha8LfghRbba8KcsGg8Ka8KcsSg8KE86bbarc94faha8KfghRbbaiRblg8Kcl4g8La8LcsSg8LE86bbarc95faha8LfghRbba8KcsGg8Ka8KcsSg8KE86bbarc96faha8KfghRbbaiRbvg8Kcl4g8La8LcsSg8LE86bbarc97faha8LfghRbba8KcsGg8Ka8KcsSg8KE86bbarc98faha8KfghRbbaiRbog8Kcl4g8La8LcsSg8LE86bbarc99faha8LfghRbba8KcsGg8Ka8KcsSg8KE86bbarc9:faha8KfghRbbaiRbrgicl4g8Ka8KcsSg8KE86bbarcufaha8KfgrRbbaicsGgiaicsSgiE86bbaraifhixekarai8Pbw83bwarai8Pbb83bbaiczfhikdnaoaC9pmbalcdfhlaoczfhraPai9RcL0mekkaoaC6moaimexokaCmva8FTmvkaqaAfhqa8Ecefg8Ecl9hmbkdndndndnawTmbasaYcd4fRbbgociGPlbedrbkaATmdazaYfh8Fazcjdfhhcbh8EaEhaina8FRbbhraahocbhlinaoahalfRbbgqce4cbaqceG9R7arfgr86bbaoadfhoaAalcefgl9hmbkaacefhaa8Fcefh8FahaAfhha8Ecefg8Ecl9hmbxikkaATmeazaYfhaazcjdfhhcbhoceh8EaKh8FinaEaofhlaa8Vbbhrcbhoinala8FaofRbbcwtahaofRbbgqVc;:FiGce4cbaqceG9R7arfgr87bbaladfhlaQaocefgofmbka8FaXfh8FcdhoaacdfhaahaXfhha8EceGhlcbh8EalmbxdkkaATmbaocl4h8EazaYfRbbhqcwhoa3hlinalRbbaotaqVhqalcefhlaocwfgoca9hmbkcbhhaEh8FaKhainazcjdfahfRbbhrcwhoaahlinalRbbaotarVhralaAfhlaocwfgoca9hmbkara8E94aq7hqcbhoa8Fhlinalaqao486bbalcefhlaocwfgoca9hmbka8Fadfh8FaacefhaahcefghaA9hmbkkaEclfhEa3clfh3aYclfgYad6mbkaza8AaAcufad2fadz:jjjjb8AaAaOfhOaihxaimbkc9:hoxdkcbc99aPax9RakSEhoxekc9:hokavcjqf8Kjjjjbaok:bsesu8Jjjjjbc;ae9Rgv8Kjjjjbc9:hodnalaeci9UgrcHf6mbcuhoaiRbbgwc;WeGc;Ge9hmbawcsGgwce0mbavc;abfcFecjez:kjjjb8Aav9cu83iUav9cu83i8Wav9cu83iyav9cu83iaav9cu83iKav9cu83izav9cu83iwav9cu83ibaialfc9WfhDaicefgiarfhqdndnaeci9pmbaqhexekcmcsawceSEhkcbhxcbhmaqhecbhlcbhoindndnaiRbbgrc;Ve0mbavc;abfaoarcu7gPcl4fcsGcitfgwydlhsawydbhzdndnarcsGgwak9pmbavalaPfcsGcdtfydbaxawEhraxawTgHfhxxekdnaeaD9nmbc9:hoxokdndnawcsSmbcehHamawcetfcWfhrxekaecefhrae8SbbgwcFeGhPdndnawcu9mmbarhexekaecvfheaPcFbGhPcrhwdninar8SbbgHcFbGawtaPVhPaHcu9kmearcefhrawcrfgwc8J9hmbxdkkarcefhekcehHaPce4cbaPceG9R7amfhrkarhmkavc;abfaocitfgwarBdbawasBdlavalcdtfarBdbavc;abfaocefcsGcitfgwazBdbawarBdlaocdfhoaHalfhldnadcd9hmbabar87elabas87edabaz87ebabcofhbxdkabarBdwabasBdlabazBdbabcxfhbxekdnarcpe0mbavalaDarcsGfRbbgwcl4gP9RcsGcdtfydbaxcefgsaPEhravalaw9RcsGcdtfydbasaPTgzfgsawcsGgPEhwaPThPdndnadcd9hmbabaw87elabar87edabax87ebcohHxekabawBdwabarBdlabaxBdbcxhHkavalcdtfaxBdbavc;abfaocitfgOarBdbaOaxBdlavalcefglcsGcdtfarBdbavc;abfaocefcsGcitfgOawBdbaOarBdlavalazfglcsGcdtfawBdbavc;abfaocdfcsGcitfgraxBdbarawBdlaocifhoabaHfhbalaPfhlasaPfhxxekdnaeaD9nmbc9:hoxlkaxcbaeRbbgwEgHarc;:eSgrfhsawcsGhOdndnawcl4gAmbascefhzxekashzavalaA9RcsGcdtfydbhskdndnaOmbazcefhxxekazhxavalaw9RcsGcdtfydbhzkdndnarTmbaecefhrxekaecdfhrae8SbegPcFeGhwdnaPcu9kmbaecofhHawcFbGhwcrhedninar8SbbgPcFbGaetawVhwaPcu9kmearcefhraecrfgec8J9hmbkaHhrxekarcefhrkawce4cbawceG9R7amfgmhHkdndnaAcsSmbarhwxekarcefhwar8SbbgecFeGhPdnaecu9kmbarcvfhsaPcFbGhPcrhedninaw8SbbgrcFbGaetaPVhParcu9kmeawcefhwaecrfgec8J9hmbkashwxekawcefhwkaPce4cbaPceG9R7amfgmhskdndnaOcsSmbawhexekawcefheaw8SbbgrcFeGhPdnarcu9kmbawcvfhzaPcFbGhPcrhrdninae8SbbgwcFbGartaPVhPawcu9kmeaecefhearcrfgrc8J9hmbkazhexekaecefhekaPce4cbaPceG9R7amfgmhzkdndnadcd9hmbabaz87elabas87edabaH87ebcohrxekabazBdwabasBdlabaHBdbcxhrkavc;abfaocitfgwasBdbawaHBdlavalcdtfaHBdbavc;abfaocefcsGcitfgwazBdbawasBdlavalcefglcsGcdtfasBdbavc;abfaocdfcsGcitfgwaHBdbawazBdlavalaATaAcsSVfglcsGcdtfazBdbalaOTaOcsSVfhlaocifhoabarfhbkaocsGhoalcsGhlaicefgiaq6mbkkcbc99aeaDSEhokavc;aef8Kjjjjbaok:clevu8Jjjjjbcz9Rhvdnalaecvf9pmbc9:skdnaiRbbc;:eGc;qeSmbcuskav9cb83iwaicefhoaialfc98fhrdnaeTmbdnadcdSmbcbhwindnaoar6mbc9:skaocefhlao8SbbgicFeGhddndnaicu9mmbalhoxekaocvfhoadcFbGhdcrhidninal8SbbgDcFbGaitadVhdaDcu9kmealcefhlaicrfgic8J9hmbxdkkalcefhokabawcdtfadc8Etc8F91adcd47avcwfadceGcdtVglydbfgiBdbalaiBdbawcefgwae9hmbxdkkcbhwindnaoar6mbc9:skaocefhlao8SbbgicFeGhddndnaicu9mmbalhoxekaocvfhoadcFbGhdcrhidninal8SbbgDcFbGaitadVhdaDcu9kmealcefhlaicrfgic8J9hmbxdkkalcefhokabawcetfadc8Etc8F91adcd47avcwfadceGcdtVglydbfgi87ebalaiBdbawcefgwae9hmbkkcbc99aoarSEk:Lvoeue99dud99eud99dndnadcl9hmbaeTmeindndnabcdfgd8Sbb:Yab8Sbbgi:Ygl:l:tabcefgv8Sbbgo:Ygr:l:tgwJbb;:9cawawNJbbbbawawJbbbb9GgDEgq:mgkaqaicb9iEalMgwawNakaqaocb9iEarMgqaqNMM:r:vglNJbbbZJbbb:;aDEMgr:lJbbb9p9DTmbar:Ohixekcjjjj94hikadai86bbdndnaqalNJbbbZJbbb:;aqJbbbb9GEMgq:lJbbb9p9DTmbaq:Ohdxekcjjjj94hdkavad86bbdndnawalNJbbbZJbbb:;awJbbbb9GEMgw:lJbbb9p9DTmbaw:Ohdxekcjjjj94hdkabad86bbabclfhbaecufgembxdkkaeTmbindndnabclfgd8Ueb:Yab8Uebgi:Ygl:l:tabcdfgv8Uebgo:Ygr:l:tgwJb;:FSawawNJbbbbawawJbbbb9GgDEgq:mgkaqaicb9iEalMgwawNakaqaocb9iEarMgqaqNMM:r:vglNJbbbZJbbb:;aDEMgr:lJbbb9p9DTmbar:Ohixekcjjjj94hikadai87ebdndnaqalNJbbbZJbbb:;aqJbbbb9GEMgq:lJbbb9p9DTmbaq:Ohdxekcjjjj94hdkavad87ebdndnawalNJbbbZJbbb:;awJbbbb9GEMgw:lJbbb9p9DTmbaw:Ohdxekcjjjj94hdkabad87ebabcwfhbaecufgembkkk:4ioiue99dud99dud99dnaeTmbcbhiabhlindndnal8Uebgv:YgoJ:ji:1Salcof8UebgrciVgw:Y:vgDNJbbbZJbbb:;avcu9kEMgq:lJbbb9p9DTmbaq:Ohkxekcjjjj94hkkalclf8Uebhvalcdf8UebhxalarcefciGcetfak87ebdndnax:YgqaDNJbbbZJbbb:;axcu9kEMgm:lJbbb9p9DTmbam:Ohxxekcjjjj94hxkabaiarciGgkfcd7cetfax87ebdndnav:YgmaDNJbbbZJbbb:;avcu9kEMgP:lJbbb9p9DTmbaP:Ohvxekcjjjj94hvkalarcufciGcetfav87ebdndnawaw2:ZgPaPMaoaoN:taqaqN:tamamN:tgoJbbbbaoJbbbb9GE:raDNJbbbZMgD:lJbbb9p9DTmbaD:Ohrxekcjjjj94hrkalakcetfar87ebalcwfhlaiclfhiaecufgembkkk9mbdnadcd4ae2gdTmbinababydbgecwtcw91:Yaece91cjjj98Gcjjj;8if::NUdbabclfhbadcufgdmbkkk:Tvirud99eudndnadcl9hmbaeTmeindndnabRbbgiabcefgl8Sbbgvabcdfgo8Sbbgrf9R:YJbbuJabcifgwRbbgdce4adVgDcd4aDVgDcl4aDVgD:Z:vgqNJbbbZMgk:lJbbb9p9DTmbak:Ohxxekcjjjj94hxkaoax86bbdndnaraif:YaqNJbbbZMgk:lJbbb9p9DTmbak:Ohoxekcjjjj94hokalao86bbdndnavaifar9R:YaqNJbbbZMgk:lJbbb9p9DTmbak:Ohixekcjjjj94hikabai86bbdndnaDadcetGadceGV:ZaqNJbbbZMgq:lJbbb9p9DTmbaq:Ohdxekcjjjj94hdkawad86bbabclfhbaecufgembxdkkaeTmbindndnab8Vebgiabcdfgl8Uebgvabclfgo8Uebgrf9R:YJbFu9habcofgw8Vebgdce4adVgDcd4aDVgDcl4aDVgDcw4aDVgD:Z:vgqNJbbbZMgk:lJbbb9p9DTmbak:Ohxxekcjjjj94hxkaoax87ebdndnaraif:YaqNJbbbZMgk:lJbbb9p9DTmbak:Ohoxekcjjjj94hokalao87ebdndnavaifar9R:YaqNJbbbZMgk:lJbbb9p9DTmbak:Ohixekcjjjj94hikabai87ebdndnaDadcetGadceGV:ZaqNJbbbZMgq:lJbbb9p9DTmbaq:Ohdxekcjjjj94hdkawad87ebabcwfhbaecufgembkkk9teiucbcbyd:K:G:cjbgeabcifc98GfgbBd:K:G:cjbdndnabZbcztgd9nmbcuhiabad9RcFFifcz4nbcuSmekaehikaik;LeeeudndnaeabVciGTmbabhixekdndnadcz9pmbabhixekabhiinaiaeydbBdbaiclfaeclfydbBdbaicwfaecwfydbBdbaicxfaecxfydbBdbaeczfheaiczfhiadc9Wfgdcs0mbkkadcl6mbinaiaeydbBdbaeclfheaiclfhiadc98fgdci0mbkkdnadTmbinaiaeRbb86bbaicefhiaecefheadcufgdmbkkabk;aeedudndnabciGTmbabhixekaecFeGc:b:c:ew2hldndnadcz9pmbabhixekabhiinaialBdbaicxfalBdbaicwfalBdbaiclfalBdbaiczfhiadc9Wfgdcs0mbkkadcl6mbinaialBdbaiclfhiadc98fgdci0mbkkdnadTmbinaiae86bbaicefhiadcufgdmbkkabkk83dbcj:Gdk8Kbbbbdbbblbbbwbbbbbbbebbbdbbblbbbwbbbbc:K:Gdkl8W:qbb",t="b9H79TebbbeKl9Gbb9Gvuuuuueu9Giuuub9Geueuixkbbebeeddddilve9Weeeviebeoweuecj:Gdkr;Neqo9TW9T9VV95dbH9F9F939H79T9F9J9H229F9Jt9VV7bb8A9TW79O9V9Wt9F9KW9J9V9KW9wWVtW949c919M9MWVbdY9TW79O9V9Wt9F9KW9J9V9KW69U9KW949c919M9MWVblE9TW79O9V9Wt9F9KW9J9V9KW69U9KW949tWG91W9U9JWbvL9TW79O9V9Wt9F9KW9J9V9KWS9P2tWV9p9JtboK9TW79O9V9Wt9F9KW9J9V9KWS9P2tWV9r919HtbrL9TW79O9V9Wt9F9KW9J9V9KWS9P2tWVT949WbwY9TW79O9V9Wt9F9KW9J9V9KWS9P2tWVJ9V29VVbDl79IV9Rbqq:I9Dklbzik94evu8Jjjjjbcz9Rhbcbheincbhdcbhiinabcwfadfaicjuaead4ceGglE86bbaialfhiadcefgdcw9hmbkaeai86b:q:W:cjbaecitab8Piw83i:q:G:cjbaecefgecjd9hmbkk:SBlEud97dur978Jjjjjbcj;kb9Rgv8Kjjjjbc9:hodnalTmbcuhoaiRbbgrc;WeGc:Ge9hmbarcsGgwce0mbc9:hoalcufadcd4cbawEgDadfgrcKcaawEgqaraq0Egk6mbaialfgxar9RhodnadTgmmbavaoad;8qbbkaicefhPcj;abad9Uc;WFbGcjdadca0EhsdndndnadTmbaoadfhzcbhHinaeaH9nmdaxaP9RaD6miabaHad2fgOavcjdfasaeaH9RaHasfae6EgAaAcsfgoc9WGgCSEhXaPaDfhQaocl4cifcd4hLavcj;cbfaCcetfhKavcj;cbfaCci2fhYavcj;cbfaCfh8AcbhEaoc;ab6h3incbh5dnawTmbaPaEcd4fRbbh5kcbh8Eavcj;cbfh8Findndndndna5a8Ecet4ciGgoc9:fPdebdkaxaQ9RaC6mwdnaCTmbavcj;cbfa8EaC2faQaC;8qbbkaQaAfhQxdkaCTmeavcj;cbfa8EaC2fcbaC;8kbxekaxaQ9RaL6moaoclVcbawEhraQaLfhocbhidna3mbaxao9Rc;Gb6mbcbhlina8FalfhidndndndndndnaQalco4fRbbgqciGarfPDbedibledibkaipxbbbbbbbbbbbbbbbbpklbxlkaiaopbblaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLgacdp:meaapmbzeHdOiAlCvXoQrLpxiiiiiiiiiiiiiiiip9oghpxiiiiiiiiiiiiiiiip8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbagaoclffa8JRb:q:W:cjbfhoxikaiaopbbwaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLpxssssssssssssssssp9oghpxssssssssssssssssp8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbagaocwffa8JRb:q:W:cjbfhoxdkaiaopbbbpklbaoczfhoxekaiaopbbdaoRbbggcitpbi:q:G:cjbagRb:q:W:cjbggpsaoRbeg8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPpklbagaocdffa8JRb:q:W:cjbfhokdndndndndndnaqcd4ciGarfPDbedibledibkaiczfpxbbbbbbbbbbbbbbbbpklbxlkaiczfaopbblaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLgacdp:meaapmbzeHdOiAlCvXoQrLpxiiiiiiiiiiiiiiiip9oghpxiiiiiiiiiiiiiiiip8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbagaoclffa8JRb:q:W:cjbfhoxikaiczfaopbbwaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLpxssssssssssssssssp9oghpxssssssssssssssssp8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbagaocwffa8JRb:q:W:cjbfhoxdkaiczfaopbbbpklbaoczfhoxekaiczfaopbbdaoRbbggcitpbi:q:G:cjbagRb:q:W:cjbggpsaoRbeg8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPpklbagaocdffa8JRb:q:W:cjbfhokdndndndndndnaqcl4ciGarfPDbedibledibkaicafpxbbbbbbbbbbbbbbbbpklbxlkaicafaopbblaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLgacdp:meaapmbzeHdOiAlCvXoQrLpxiiiiiiiiiiiiiiiip9oghpxiiiiiiiiiiiiiiiip8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbagaoclffa8JRb:q:W:cjbfhoxikaicafaopbbwaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLpxssssssssssssssssp9oghpxssssssssssssssssp8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbagaocwffa8JRb:q:W:cjbfhoxdkaicafaopbbbpklbaoczfhoxekaicafaopbbdaoRbbggcitpbi:q:G:cjbagRb:q:W:cjbggpsaoRbeg8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPpklbagaocdffa8JRb:q:W:cjbfhokdndndndndndnaqco4arfPDbedibledibkaic8Wfpxbbbbbbbbbbbbbbbbpklbxlkaic8Wfaopbblaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLgacdp:meaapmbzeHdOiAlCvXoQrLpxiiiiiiiiiiiiiiiip9oghpxiiiiiiiiiiiiiiiip8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Ngicitpbi:q:G:cjbaiRb:q:W:cjbgipsaap5e9cjF;8;4;W;G;ab9:9cU1:Ngqcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbaiaoclffaqRb:q:W:cjbfhoxikaic8Wfaopbbwaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLpxssssssssssssssssp9oghpxssssssssssssssssp8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Ngicitpbi:q:G:cjbaiRb:q:W:cjbgipsaap5e9cjF;8;4;W;G;ab9:9cU1:Ngqcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spklbaiaocwffaqRb:q:W:cjbfhoxdkaic8Wfaopbbbpklbaoczfhoxekaic8WfaopbbdaoRbbgicitpbi:q:G:cjbaiRb:q:W:cjbgipsaoRbegqcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPpklbaiaocdffaqRb:q:W:cjbfhokalc;abfhialcjefaC0meaihlaxao9Rc;Fb0mbkkdnaiaC9pmbaici4hlinaxao9RcK6mwa8FaifhqdndndndndndnaQaico4fRbbalcoG4ciGarfPDbedibledibkaqpxbbbbbbbbbbbbbbbbpkbbxlkaqaopbblaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLgacdp:meaapmbzeHdOiAlCvXoQrLpxiiiiiiiiiiiiiiiip9oghpxiiiiiiiiiiiiiiiip8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spkbbagaoclffa8JRb:q:W:cjbfhoxikaqaopbbwaopbbbgaclp:meaapmbzeHdOiAlCvXoQrLpxssssssssssssssssp9oghpxssssssssssssssssp8Jgap5b9cjF;8;4;W;G;ab9:9cU1:Nggcitpbi:q:G:cjbagRb:q:W:cjbggpsaap5e9cjF;8;4;W;G;ab9:9cU1:Ng8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPahaap9spkbbagaocwffa8JRb:q:W:cjbfhoxdkaqaopbbbpkbbaoczfhoxekaqaopbbdaoRbbggcitpbi:q:G:cjbagRb:q:W:cjbggpsaoRbeg8Jcitpbi:q:G:cjbp9UpmbedilvorzHOACXQLpPpkbbagaocdffa8JRb:q:W:cjbfhokalcdfhlaiczfgiaC6mbkkaohQaoTmoka8FaCfh8Fa8Ecefg8Ecl9hmbkdndndndnawTmbazaEcd4fRbbglciGPlbedwbkaCTmdaXaEfhlavaEfpbdbh8Kcbhoinalavcj;cbfaofpblbg8La8Aaofpblbg8MpmbzeHdOiAlCvXoQrLg8NaKaofpblbgyaYaofpblbg8PpmbzeHdOiAlCvXoQrLgIpmbezHdiOAlvCXorQLgacep9Taapxeeeeeeeeeeeeeeeeghp9op9Hp9rgaa8Kp9Ug8Kp9Abbbaladfgla8Kaaaapmlvorlvorlvorlvorp9Ug8Kp9Abbbaladfgla8KaaaapmwDqkwDqkwDqkwDqkp9Ug8Kp9Abbbaladfgla8KaaaapmxmPsxmPsxmPsxmPsp9Ug8Kp9Abbbaladfgla8Ka8NaIpmwDKYqk8AExm35Ps8E8Fgacep9Taaahp9op9Hp9rgap9Ug8Kp9Abbbaladfgla8Kaaaapmlvorlvorlvorlvorp9Ug8Kp9Abbbaladfgla8KaaaapmwDqkwDqkwDqkwDqkp9Ug8Kp9Abbbaladfgla8KaaaapmxmPsxmPsxmPsxmPsp9Ug8Kp9Abbbaladfgla8Ka8La8MpmwKDYq8AkEx3m5P8Es8Fg8Laya8PpmwKDYq8AkEx3m5P8Es8Fg8MpmbezHdiOAlvCXorQLgacep9Taaahp9op9Hp9rgap9Ug8Kp9Abbbaladfgla8Kaaaapmlvorlvorlvorlvorp9Ug8Kp9Abbbaladfgla8KaaaapmwDqkwDqkwDqkwDqkp9Ug8Kp9Abbbaladfgla8KaaaapmxmPsxmPsxmPsxmPsp9Ug8Kp9Abbbaladfgla8Ka8La8MpmwDKYqk8AExm35Ps8E8Fgacep9Taaahp9op9Hp9rgap9Ughp9Abbbaladfglahaaaapmlvorlvorlvorlvorp9Ughp9AbbbaladfglahaaaapmwDqkwDqkwDqkwDqkp9Ughp9AbbbaladfglahaaaapmxmPsxmPsxmPsxmPsp9Ug8Kp9AbbbaladfhlaoczfgoaC6mbxikkaCTmeaXaEfhlavaEfpbdbh8Kcbhoinalavcj;cbfaofpblbg8La8Aaofpblbg8MpmbzeHdOiAlCvXoQrLg8NaKaofpblbgyaYaofpblbg8PpmbzeHdOiAlCvXoQrLgIpmbezHdiOAlvCXorQLgacep:neaapxebebebebebebebebghp9op:bep9rgaa8Kp:oeg8Kp9Abbbaladfgla8Kaaaapmlvorlvorlvorlvorp:oeg8Kp9Abbbaladfgla8KaaaapmwDqkwDqkwDqkwDqkp:oeg8Kp9Abbbaladfgla8KaaaapmxmPsxmPsxmPsxmPsp:oeg8Kp9Abbbaladfgla8Ka8NaIpmwDKYqk8AExm35Ps8E8Fgacep:neaaahp9op:bep9rgap:oeg8Kp9Abbbaladfgla8Kaaaapmlvorlvorlvorlvorp:oeg8Kp9Abbbaladfgla8KaaaapmwDqkwDqkwDqkwDqkp:oeg8Kp9Abbbaladfgla8KaaaapmxmPsxmPsxmPsxmPsp:oeg8Kp9Abbbaladfgla8Ka8La8MpmwKDYq8AkEx3m5P8Es8Fg8Laya8PpmwKDYq8AkEx3m5P8Es8Fg8MpmbezHdiOAlvCXorQLgacep:neaaahp9op:bep9rgap:oeg8Kp9Abbbaladfgla8Kaaaapmlvorlvorlvorlvorp:oeg8Kp9Abbbaladfgla8KaaaapmwDqkwDqkwDqkwDqkp:oeg8Kp9Abbbaladfgla8KaaaapmxmPsxmPsxmPsxmPsp:oeg8Kp9Abbbaladfgla8Ka8La8MpmwDKYqk8AExm35Ps8E8Fgacep:neaaahp9op:bep9rgap:oeghp9Abbbaladfglahaaaapmlvorlvorlvorlvorp:oeghp9AbbbaladfglahaaaapmwDqkwDqkwDqkwDqkp:oeghp9AbbbaladfglahaaaapmxmPsxmPsxmPsxmPsp:oeg8Kp9AbbbaladfhlaoczfgoaC6mbxdkkaCTmbaXaEfhrcbhocbalcl4gl9Rc8FGhiavaEfpbdbhhinaravcj;cbfaofpblbg8Ka8Aaofpblbg8LpmbzeHdOiAlCvXoQrLg8MaKaofpblbg8NaYaofpblbgypmbzeHdOiAlCvXoQrLg8PpmbezHdiOAlvCXorQLgaaip:Reaaalp:Tep9qgaahp9rghp9Abbbaradfgrahaaaapmlvorlvorlvorlvorp9rghp9AbbbaradfgrahaaaapmwDqkwDqkwDqkwDqkp9rghp9AbbbaradfgrahaaaapmxmPsxmPsxmPsxmPsp9rghp9Abbbaradfgraha8Ma8PpmwDKYqk8AExm35Ps8E8Fgaaip:Reaaalp:Tep9qgap9rghp9Abbbaradfgrahaaaapmlvorlvorlvorlvorp9rghp9AbbbaradfgrahaaaapmwDqkwDqkwDqkwDqkp9rghp9AbbbaradfgrahaaaapmxmPsxmPsxmPsxmPsp9rghp9Abbbaradfgraha8Ka8LpmwKDYq8AkEx3m5P8Es8Fg8Ka8NaypmwKDYq8AkEx3m5P8Es8Fg8LpmbezHdiOAlvCXorQLgaaip:Reaaalp:Tep9qgap9rghp9Abbbaradfgrahaaaapmlvorlvorlvorlvorp9rghp9AbbbaradfgrahaaaapmwDqkwDqkwDqkwDqkp9rghp9AbbbaradfgrahaaaapmxmPsxmPsxmPsxmPsp9rghp9Abbbaradfgraha8Ka8LpmwDKYqk8AExm35Ps8E8Fgaaip:Reaaalp:Tep9qgap9rghp9Abbbaradfgrahaaaapmlvorlvorlvorlvorp9rghp9AbbbaradfgrahaaaapmwDqkwDqkwDqkwDqkp9rghp9AbbbaradfgrahaaaapmxmPsxmPsxmPsxmPsp9rghp9AbbbaradfhraoczfgoaC6mbkkaEclfgEad6mbkdnaXavcjdf9hmbaAad2goTmbaOavcjdfao;8qbbkdnammbavaXaAcufad2fad;8qbbkaAaHfhHc9:hoaQhPaQmbxlkkaeTmbaDalfhrcbhocuhlinaralaD9RglfaD6mdasaeao9Raoasfae6Eaofgoae6mbkaial9RhPkcbc99axaP9RakSEhoxekc9:hokavcj;kbf8Kjjjjbaokwbz:bjjjbkpPesu8Jjjjjbc;ae9Rgv8Kjjjjbc9:hodnalaeci9UgrcHf6mbcuhoaiRbbgwc;WeGc;Ge9hmbawcsGgwce0mbavc;abfcFecje;8kbav9cu83iUav9cu83i8Wav9cu83iyav9cu83iaav9cu83iKav9cu83izav9cu83iwav9cu83ibaialfc9WfhDaicefgiarfhqdndnaeci9pmbaqhexekcmcsawceSEhkcbhxcbhmaqhecbhlcbhoindndnaiRbbgrc;Ve0mbavc;abfaoarcu7gPcl4fcsGcitfgwydlhsawydbhzdndnarcsGgwak9pmbavalaPfcsGcdtfydbaxawEhraxawTgHfhxxekdnaeaD9nmbc9:hoxokdndnawcsSmbcehHamawcetfcWfhrxekaecefhrae8SbbgwcFeGhPdndnawcu9mmbarhexekaecvfheaPcFbGhPcrhwdninar8SbbgHcFbGawtaPVhPaHcu9kmearcefhrawcrfgwc8J9hmbxdkkarcefhekcehHaPce4cbaPceG9R7amfhrkarhmkavc;abfaocitfgwarBdbawasBdlavalcdtfarBdbavc;abfaocefcsGcitfgwazBdbawarBdlaocdfhoaHalfhldnadcd9hmbabar87elabas87edabaz87ebabcofhbxdkabarBdwabasBdlabazBdbabcxfhbxekdnarcpe0mbavalaDarcsGfRbbgwcl4gP9RcsGcdtfydbaxcefgsaPEhravalaw9RcsGcdtfydbasaPTgzfgsawcsGgPEhwaPThPdndnadcd9hmbabaw87elabar87edabax87ebcohHxekabawBdwabarBdlabaxBdbcxhHkavalcdtfaxBdbavc;abfaocitfgOarBdbaOaxBdlavalcefglcsGcdtfarBdbavc;abfaocefcsGcitfgOawBdbaOarBdlavalazfglcsGcdtfawBdbavc;abfaocdfcsGcitfgraxBdbarawBdlaocifhoabaHfhbalaPfhlasaPfhxxekdnaeaD9nmbc9:hoxlkaxcbaeRbbgwEgHarc;:eSgrfhsawcsGhOdndnawcl4gAmbascefhzxekashzavalaA9RcsGcdtfydbhskdndnaOmbazcefhxxekazhxavalaw9RcsGcdtfydbhzkdndnarTmbaecefhrxekaecdfhrae8SbegPcFeGhwdnaPcu9kmbaecofhHawcFbGhwcrhedninar8SbbgPcFbGaetawVhwaPcu9kmearcefhraecrfgec8J9hmbkaHhrxekarcefhrkawce4cbawceG9R7amfgmhHkdndnaAcsSmbarhwxekarcefhwar8SbbgecFeGhPdnaecu9kmbarcvfhsaPcFbGhPcrhedninaw8SbbgrcFbGaetaPVhParcu9kmeawcefhwaecrfgec8J9hmbkashwxekawcefhwkaPce4cbaPceG9R7amfgmhskdndnaOcsSmbawhexekawcefheaw8SbbgrcFeGhPdnarcu9kmbawcvfhzaPcFbGhPcrhrdninae8SbbgwcFbGartaPVhPawcu9kmeaecefhearcrfgrc8J9hmbkazhexekaecefhekaPce4cbaPceG9R7amfgmhzkdndnadcd9hmbabaz87elabas87edabaH87ebcohrxekabazBdwabasBdlabaHBdbcxhrkavc;abfaocitfgwasBdbawaHBdlavalcdtfaHBdbavc;abfaocefcsGcitfgwazBdbawasBdlavalcefglcsGcdtfasBdbavc;abfaocdfcsGcitfgwaHBdbawazBdlavalaATaAcsSVfglcsGcdtfazBdbalaOTaOcsSVfhlaocifhoabarfhbkaocsGhoalcsGhlaicefgiaq6mbkkcbc99aeaDSEhokavc;aef8Kjjjjbaok:clevu8Jjjjjbcz9Rhvdnalaecvf9pmbc9:skdnaiRbbc;:eGc;qeSmbcuskav9cb83iwaicefhoaialfc98fhrdnaeTmbdnadcdSmbcbhwindnaoar6mbc9:skaocefhlao8SbbgicFeGhddndnaicu9mmbalhoxekaocvfhoadcFbGhdcrhidninal8SbbgDcFbGaitadVhdaDcu9kmealcefhlaicrfgic8J9hmbxdkkalcefhokabawcdtfadc8Etc8F91adcd47avcwfadceGcdtVglydbfgiBdbalaiBdbawcefgwae9hmbxdkkcbhwindnaoar6mbc9:skaocefhlao8SbbgicFeGhddndnaicu9mmbalhoxekaocvfhoadcFbGhdcrhidninal8SbbgDcFbGaitadVhdaDcu9kmealcefhlaicrfgic8J9hmbxdkkalcefhokabawcetfadc8Etc8F91adcd47avcwfadceGcdtVglydbfgi87ebalaiBdbawcefgwae9hmbkkcbc99aoarSEk;Toio97eue97aec98Ghedndnadcl9hmbaeTmecbhdinababpbbbgicKp:RecKp:Sep;6eglaicwp:RecKp:Sep;6ealp;Geaiczp:RecKp:Sep;6egvp;Gep;Kep;Legopxbbbbbbbbbbbbbbbbp:2egralpxbbbjbbbjbbbjbbbjgwp9op9rp;Keglpxbb;:9cbb;:9cbb;:9cbb;:9calalp;Meaoaop;Meavaravawp9op9rp;Keglalp;Mep;Kep;Kep;Jep;Negvp;Mepxbbn0bbn0bbn0bbn0grp;KepxFbbbFbbbFbbbFbbbp9oaipxbbbFbbbFbbbFbbbFp9op9qalavp;Mearp;Kecwp:RepxbFbbbFbbbFbbbFbbp9op9qaoavp;Mearp;Keczp:RepxbbFbbbFbbbFbbbFbp9op9qpkbbabczfhbadclfgdae6mbxdkkaeTmbcbhdinabczfgDaDpbbbgipxbbbbbbFFbbbbbbFFgwp9oabpbbbgoaipmbediwDqkzHOAKY8AEgvczp:Reczp:Sep;6eglaoaipmlvorxmPsCXQL358E8FpxFubbFubbFubbFubbp9op;6eavczp:Sep;6egvp;Gealp;Gep;Kep;Legipxbbbbbbbbbbbbbbbbp:2egralpxbbbjbbbjbbbjbbbjgqp9op9rp;Keglpxb;:FSb;:FSb;:FSb;:FSalalp;Meaiaip;Meavaravaqp9op9rp;Keglalp;Mep;Kep;Kep;Jep;Negvp;Mepxbbn0bbn0bbn0bbn0grp;KepxFFbbFFbbFFbbFFbbp9oaiavp;Mearp;Keczp:Rep9qgialavp;Mearp;KepxFFbbFFbbFFbbFFbbp9oglpmwDKYqk8AExm35Ps8E8Fp9qpkbbabaoawp9oaialpmbezHdiOAlvCXorQLp9qpkbbabcafhbadclfgdae6mbkkk;2ileue97euo97dnaec98GgiTmbcbheinabcKfpx:ji:1S:ji:1S:ji:1S:ji:1SabpbbbglabczfgvpbbbgopmlvorxmPsCXQL358E8Fgrczp:Segwpxibbbibbbibbbibbbp9qp;6egDp;NegqaDaDp;MegDaDp;KealaopmbediwDqkzHOAKY8AEgDczp:Reczp:Sep;6eglalp;MeaDczp:Sep;6egoaop;Mearczp:Reczp:Sep;6egrarp;Mep;Kep;Kep;Lepxbbbbbbbbbbbbbbbbp:4ep;Jep;Mepxbbn0bbn0bbn0bbn0gDp;KepxFFbbFFbbFFbbFFbbgkp9oaqaop;MeaDp;Keczp:Rep9qgoaqalp;MeaDp;Keakp9oaqarp;MeaDp;Keczp:Rep9qgDpmwDKYqk8AExm35Ps8E8Fglp5eawclp:RegqpEi:T:j83ibavalp5baqpEd:T:j83ibabcwfaoaDpmbezHdiOAlvCXorQLgDp5eaqpEe:T:j83ibabaDp5baqpEb:T:j83ibabcafhbaeclfgeai6mbkkkuee97dnadcd4ae2c98GgeTmbcbhdinababpbbbgicwp:Recwp:Sep;6eaicep:SepxbbjFbbjFbbjFbbjFp9opxbbjZbbjZbbjZbbjZp:Uep;Mepkbbabczfhbadclfgdae6mbkkk:Sodw97euaec98Ghedndnadcl9hmbaeTmecbhdinabpxbbuJbbuJbbuJbbuJabpbbbgicKp:TeglaicYp:Tep9qgvcdp:Teavp9qgvclp:Teavp9qgop;6ep;Negvaicwp:RecKp:SegraipxFbbbFbbbFbbbFbbbgwp9ogDp:Uep;6ep;Mepxbbn0bbn0bbn0bbn0gqp;Kecwp:RepxbFbbbFbbbFbbbFbbp9oavaDarp:Xeaiczp:RecKp:Segip:Uep;6ep;Meaqp;Keawp9op9qavaDaraip:Uep:Xep;6ep;Meaqp;Keczp:RepxbbFbbbFbbbFbbbFbp9op9qavaoalcep:Rep9oalpxebbbebbbebbbebbbp9op9qp;6ep;Meaqp;KecKp:Rep9qpkbbabczfhbadclfgdae6mbxdkkaeTmbcbhdinabczfgkpxbFu9hbFu9hbFu9hbFu9habpbbbglakpbbbgrpmlvorxmPsCXQL358E8Fgvczp:TegqavcHp:Tep9qgicdp:Teaip9qgiclp:Teaip9qgicwp:Teaip9qgop;6ep;NegialarpmbediwDqkzHOAKY8AEgDpxFFbbFFbbFFbbFFbbglp9ograDczp:Segwp:Ueavczp:Reczp:SegDp:Xep;6ep;Mepxbbn0bbn0bbn0bbn0gvp;Kealp9oaiarawaDp:Uep:Xep;6ep;Meavp;Keczp:Rep9qgwaiaoaqcep:Rep9oaqpxebbbebbbebbbebbbp9op9qp;6ep;Meavp;Keczp:ReaiaDarp:Uep;6ep;Meavp;Kealp9op9qgipmwDKYqk8AExm35Ps8E8FpkbbabawaipmbezHdiOAlvCXorQLpkbbabcafhbadclfgdae6mbkkk9teiucbcbydj:G:cjbgeabcifc98GfgbBdj:G:cjbdndnabZbcztgd9nmbcuhiabad9RcFFifcz4nbcuSmekaehikaikkxebcj:Gdklz:zbb",r=new Uint8Array([0,97,115,109,1,0,0,0,1,4,1,96,0,0,3,3,2,0,0,5,3,1,0,1,12,1,0,10,22,2,12,0,65,0,65,0,65,0,252,10,0,0,11,7,0,65,0,253,15,26,11]),a=new Uint8Array([32,0,65,2,1,106,34,33,3,128,11,4,13,64,6,253,10,7,15,116,127,5,8,12,40,16,19,54,20,9,27,255,113,17,42,67,24,23,146,148,18,14,22,45,70,69,56,114,101,21,25,63,75,136,108,28,118,29,73,115]);if(typeof WebAssembly!="object")return{supported:!1};var i=WebAssembly.validate(r)?o(t):o(e),n,s=WebAssembly.instantiate(i,{}).then(function(x){n=x.instance,n.exports.__wasm_call_ctors()});function o(x){for(var b=new Uint8Array(x.length),y=0;y<x.length;++y){var _=x.charCodeAt(y);b[y]=_>96?_-97:_>64?_-39:_+4}for(var A=0,y=0;y<x.length;++y)b[A++]=b[y]<60?a[b[y]]:(b[y]-60)*64+b[++y];return b.buffer.slice(0,A)}function l(x,b,y,_,A,w,k){var T=x.exports.sbrk,R=_+3&-4,h=T(R*A),E=T(w.length),F=new Uint8Array(x.exports.memory.buffer);F.set(w,E);var B=b(h,_,A,E,w.length);if(B==0&&k&&k(h,R,A),y.set(F.subarray(h,h+_*A)),T(h-T(0)),B!=0)throw new Error("Malformed buffer data: "+B)}var f={NONE:"",OCTAHEDRAL:"meshopt_decodeFilterOct",QUATERNION:"meshopt_decodeFilterQuat",EXPONENTIAL:"meshopt_decodeFilterExp",COLOR:"meshopt_decodeFilterColor"},c={ATTRIBUTES:"meshopt_decodeVertexBuffer",TRIANGLES:"meshopt_decodeIndexBuffer",INDICES:"meshopt_decodeIndexSequence"},d=[],u=0;function m(x){var b={object:new Worker(x),pending:0,requests:{}};return b.object.onmessage=function(y){var _=y.data;b.pending-=_.count,b.requests[_.id][_.action](_.value),delete b.requests[_.id]},b}function g(x){for(var b="self.ready = WebAssembly.instantiate(new Uint8Array(["+new Uint8Array(i)+"]), {}).then(function(result) { result.instance.exports.__wasm_call_ctors(); return result.instance; });self.onmessage = "+v.name+";"+l.toString()+v.toString(),y=new Blob([b],{type:"text/javascript"}),_=URL.createObjectURL(y),A=d.length;A<x;++A)d[A]=m(_);for(var A=x;A<d.length;++A)d[A].object.postMessage({});d.length=x,URL.revokeObjectURL(_)}function p(x,b,y,_,A){for(var w=d[0],k=1;k<d.length;++k)d[k].pending<w.pending&&(w=d[k]);return new Promise(function(T,R){var h=new Uint8Array(y),E=++u;w.pending+=x,w.requests[E]={resolve:T,reject:R},w.object.postMessage({id:E,count:x,size:b,source:h,mode:_,filter:A},[h.buffer])})}function v(x){var b=x.data;self.ready.then(function(y){if(!b.id)return self.close();try{var _=new Uint8Array(b.count*b.size);l(y,y.exports[b.mode],_,b.count,b.size,b.source,y.exports[b.filter]),self.postMessage({id:b.id,count:b.count,action:"resolve",value:_},[_.buffer])}catch(A){self.postMessage({id:b.id,count:b.count,action:"reject",value:A})}})}return{ready:s,supported:!0,useWorkers:function(x){g(x)},decodeVertexBuffer:function(x,b,y,_,A){l(n,n.exports.meshopt_decodeVertexBuffer,x,b,y,_,n.exports[f[A]])},decodeIndexBuffer:function(x,b,y,_){l(n,n.exports.meshopt_decodeIndexBuffer,x,b,y,_)},decodeIndexSequence:function(x,b,y,_){l(n,n.exports.meshopt_decodeIndexSequence,x,b,y,_)},decodeGltfBuffer:function(x,b,y,_,A,w){l(n,n.exports[c[A]],x,b,y,_,n.exports[f[w]])},decodeGltfBufferAsync:function(x,b,y,_,A){return d.length>0?p(x,b,y,c[_],f[A]):s.then(function(){var w=new Uint8Array(x*b);return l(n,n.exports[c[_]],w,x,b,y,n.exports[f[A]]),w})}}})();var j_=[171,75,84,88,32,50,48,187,13,10,26,10],N_=132,G_=104,U_=44,q_=152,qb=e=>Number.isInteger(e)&&e>=4&&e<=2048&&e%4===0;function W_(e,t,r){for(let a=0;a<2;a++){let i=a?t:e,n=i>>11,s=i>>5&63,o=i&31;r.set([n<<3|n>>2,s<<2|s>>4,o<<3|o>>2],a*3)}for(let a=0;a<3;a++)r[6+a]=e>t?Math.floor((2*r[a]+r[3+a]+1)/3):r[a]+r[3+a]>>1,r[9+a]=e>t?Math.floor((r[a]+2*r[3+a]+1)/3):0}function Wb(e){if(!(e instanceof Uint8Array)||e.length<q_||!j_.every((f,c)=>f===e[c]))throw new TypeError("Expected KTX2 texture bytes");let t=new DataView(e.buffer,e.byteOffset,e.byteLength),r=f=>t.getUint32(f,!0),a=r(20),i=r(24),n=a*i/2;if(!qb(a)||!qb(i)||r(12)!==N_||r(16)!==1||r(28)||r(32)||r(36)!==1||r(40)!==1||r(44)||r(56)||r(60)||t.getBigUint64(64,!0)||t.getBigUint64(72,!0))throw new RangeError("Expected one opaque BC1 sRGB KTX2 level with default orientation and no metadata");let s=r(48),o=r(52),l=Number(t.getBigUint64(80,!0));if(s!==G_||o!==U_||r(s)!==o||r(s+12)!==131456||r(s+16)!==771||r(s+20)!==8||!Number.isSafeInteger(l)||l<s+o||l%8||l+n!==e.length||t.getBigUint64(88,!0)!==BigInt(n)||t.getBigUint64(96,!0)!==BigInt(n))throw new RangeError("Invalid BC1 KTX2 level index or format descriptor");return{width:a,height:i,blocks:e.subarray(l)}}function Vb({width:e,height:t,blocks:r}){let a=new DataView(r.buffer,r.byteOffset,r.length),i=new Uint8Array(e*t*4),n=new Uint8Array(12);for(let s=0,o=0;s<t;s+=4)for(let l=0;l<e;l+=4,o+=8){W_(a.getUint16(o,!0),a.getUint16(o+2,!0),n);let f=a.getUint32(o+4,!0);for(let c=0;c<16;c++){let d=((s+(c>>2))*e+l+(c&3))*4,u=(f>>>2*c&3)*3;i[d]=n[u],i[d+1]=n[u+1],i[d+2]=n[u+2],i[d+3]=255}}return i}var V_="INKSCN01",$_=64*1024**2,K_=32,$b=25e4,Kb=75e4,X_=4194304,H_=1024**2,an=(e,t)=>Number.isInteger(e)&&e>0&&e<=t,ps=e=>typeof e=="string"&&!!e.trim();async function id(e,t){let r=new Blob([e]).stream().pipeThrough(new DecompressionStream("deflate")).getReader(),a=new Uint8Array(t),i=0;try{for(;;){let{value:n,done:s}=await r.read();if(s)break;if(i+n.length>t)throw new RangeError("Scenery payload exceeded its decoded size");a.set(n,i),i+=n.length}if(i!==t)throw new RangeError("Scenery payload has the wrong decoded size");return a}finally{await r.cancel()}}async function Xb(e,{toolkit:t}={}){let r=t?.KIT?.sceneMeshes??t?.sceneMeshes;if(!r)throw new TypeError("Supply the Ink toolkit to build scenery meshes");if(!(e instanceof Uint8Array)||e.length<12||e.length>$_||!Array.from(V_).every((b,y)=>b.charCodeAt(0)===e[y]))throw new TypeError("Expected a v1 Ink scenery pack");let i=new DataView(e.buffer,e.byteOffset,e.byteLength).getUint32(8,!0),n=12+i;if(!an(i,H_)||n>=e.length)throw new RangeError("Invalid scenery manifest length");let{format:s,version:o,id:l,meshes:f}=JSON.parse(new TextDecoder("utf-8",{fatal:!0}).decode(e.subarray(12,n)));if(s!=="ink-studio/scenery-pack"||o!==1||!ps(l)||!Array.isArray(f)||!an(f.length,K_)||new Set(f.map(b=>b?.id)).size!==f.length)throw new TypeError("Invalid scenery pack manifest");let c=n,d=0,u=0,m=0,g=b=>{if(!an(b,e.length-c))throw new RangeError("Invalid scenery section length");let y=e.subarray(c,c+b);return c+=b,y},p=f.map(b=>{let{id:y,objectId:_,partId:A,vertexCount:w,indexCount:k,vertexBytes:T,indexBytes:R,faceBytes:h,materials:E}=b;if(!ps(y)||!ps(_)||A!==void 0&&!ps(A)||!an(w,$b)||!an(k,Kb)||k%3||!Array.isArray(E)||!an(E.length,64)||!h&&E.length!==1||new Set(E.map(S=>S?.id)).size!==E.length)throw new RangeError("Invalid scenery mesh record");if(d+=w,u+=k,d>$b||u>Kb)throw new RangeError("Scenery exceeds the geometry budget");let F=g(T),B=g(R),z=h===void 0?void 0:g(h),M=E.map(S=>{if(!ps(S?.id)||!Number.isInteger(S.color)||S.color<0||S.color>16777215||!Number.isFinite(S.alphaCutoff)||S.alphaCutoff<0||S.alphaCutoff>1)throw new RangeError("Invalid scenery material");let I=S.texture;if(I===void 0)return{material:S};let{width:D,height:L,codec:P,palette:j,coverage:U,length:O}=I;if(!an(D,2048)||!an(L,2048)||!["ktx2-bc1","rgba-deflate","indexed-deflate"].includes(P)||P==="indexed-deflate"&&(!Array.isArray(j)||!an(j.length,256)||j.some(q=>!Number.isInteger(q)||q<0||q>16777215)||typeof U!="boolean"))throw new RangeError("Invalid scenery texture record");if(m+=D*L,m>X_)throw new RangeError("Scenery exceeds the texture budget");return{material:S,payload:g(O)}});return{row:b,vertex:F,index:B,faces:z,textures:M}});if(c!==e.length)throw new RangeError("Unexpected bytes after the scenery pack");if(!ds.supported)throw new Error("Scenery mesh decoding needs WebAssembly");await ds.ready;let v=[],x=[];for(let{row:b,vertex:y,index:_,faces:A,textures:w}of p){let{id:k,objectId:T,partId:R,vertexCount:h,indexCount:E}=b,F=h<=65536?2:4,B=new Uint8Array(h*20),z=new Uint8Array(E*F);ds.decodeVertexBuffer(B,h,20,y),ds.decodeIndexSequence(z,E,F,_);let M=new DataView(B.buffer),S=new DataView(z.buffer),I=new Float32Array(h*3),D=new Float32Array(h*2),L=new Uint32Array(E);for(let O=0;O<h;O++){for(let q=0;q<3;q++)I[O*3+q]=M.getFloat32(O*20+q*4,!0);for(let q=0;q<2;q++)D[O*2+q]=M.getFloat32(O*20+12+q*4,!0)}for(let O=0;O<E;O++)L[O]=F===2?S.getUint16(O*2,!0):S.getUint32(O*4,!0);let P=A&&await id(A,E/3),j=[],U=[];for(let{material:O,payload:q}of w){let W={id:O.id,color:O.color,alphaCutoff:O.alphaCutoff};if(!q){j.push(W);continue}let{width:Y,height:K,codec:ae,palette:te,coverage:pe}=O.texture,oe=Y*K,$,ne;if(ae==="ktx2-bc1"){let G=Wb(q);if(G.width!==Y||G.height!==K)throw new RangeError("KTX2 dimensions disagree with the scenery record");let J={...G,blocks:Uint8Array.from(G.blocks)};$={width:Y,height:K,pixels:Vb(J),blockTexture:J},ne=oe*4}else if(ae==="indexed-deflate"){ne=oe*(pe?2:1);let G=await id(q,ne);$={width:Y,height:K,palette:te,indices:G.subarray(0,oe),...pe&&{coverage:G.subarray(oe)}}}else ne=oe*4,$={width:Y,height:K,pixels:await id(q,ne)};j.push({...W,mipmaps:!1,texture:$}),U.push({id:O.id,codec:ae,width:Y,height:K,packedBytes:q.length,decodedBytes:ne})}v.push({id:k,objectId:T,partId:R,positions:I,uvs:D,indices:L,faceMaterials:P,materials:j}),x.push({id:k,vertices:h,triangles:E/3,geometry:{codec:"meshopt",packedBytes:y.length+_.length+(A?.length??0),decodedBytes:B.length+z.length+(P?.length??0)},textures:U})}return{id:l,assets:v,meshes:v.map(b=>r.create(b)),receipt:{format:s,version:o,id:l,bytes:e.length,manifestBytes:n,meshes:x}}}return xg(Y_);})();
