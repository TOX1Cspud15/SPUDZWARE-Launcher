"""Headless GLES render of the actual C++ mesh and actual production shaders; not a Quest FPS test."""
import ctypes as C,ctypes.util,json,re,pathlib,sys,numpy as np
from PIL import Image
root=pathlib.Path(__file__).resolve().parents[2]
data=json.loads(pathlib.Path(sys.argv[1]).read_text());v=np.array(data['vertices'],dtype=np.float32)
egl=C.CDLL(ctypes.util.find_library('EGL'));gl=C.CDLL(ctypes.util.find_library('GLESv2'))
def function(lib,name,result,args):
 try:f=getattr(lib,name)
 except AttributeError:
  address=egl.eglGetProcAddress(name.encode());assert address,name;f=C.CFUNCTYPE(result,*args)(address);setattr(lib,name,f)
 f.restype=result;f.argtypes=args;return f
ptr=C.c_void_p;i=C.c_int;u=C.c_uint;f=C.c_float;b=C.c_ubyte
function(egl,'eglGetProcAddress',ptr,[C.c_char_p]);platform=C.CFUNCTYPE(ptr,u,ptr,C.POINTER(i))(egl.eglGetProcAddress(b'eglGetPlatformDisplayEXT'));display=platform(0x31DD,None,None)
function(egl,'eglInitialize',u,[ptr,C.POINTER(i),C.POINTER(i)]);major=i();minor=i();assert egl.eglInitialize(display,C.byref(major),C.byref(minor))
function(egl,'eglChooseConfig',u,[ptr,C.POINTER(i),C.POINTER(ptr),i,C.POINTER(i)]);attrs=(i*13)(0x3033,1,0x3040,0x0040,0x3024,8,0x3023,8,0x3022,8,0x3025,24,0x3038);config=ptr();count=i();assert egl.eglChooseConfig(display,attrs,C.byref(config),1,C.byref(count)) and count.value
function(egl,'eglBindAPI',u,[u]);assert egl.eglBindAPI(0x30A0)
function(egl,'eglCreateContext',ptr,[ptr,ptr,ptr,C.POINTER(i)]);context=egl.eglCreateContext(display,config,None,(i*3)(0x3098,3,0x3038));assert context
width,height=1600,1000;function(egl,'eglCreatePbufferSurface',ptr,[ptr,ptr,C.POINTER(i)]);surface=egl.eglCreatePbufferSurface(display,config,(i*5)(0x3057,width,0x3056,height,0x3038));assert surface
function(egl,'eglMakeCurrent',u,[ptr,ptr,ptr,ptr]);assert egl.eglMakeCurrent(display,surface,surface,context)
for name,result,args in [('glCreateShader',u,[u]),('glShaderSource',None,[u,i,C.POINTER(C.c_char_p),C.POINTER(i)]),('glCompileShader',None,[u]),('glGetShaderiv',None,[u,u,C.POINTER(i)]),('glGetShaderInfoLog',None,[u,i,C.POINTER(i),C.c_char_p]),('glCreateProgram',u,[]),('glAttachShader',None,[u,u]),('glLinkProgram',None,[u]),('glGetProgramiv',None,[u,u,C.POINTER(i)]),('glGetProgramInfoLog',None,[u,i,C.POINTER(i),C.c_char_p]),('glUseProgram',None,[u]),('glGenVertexArrays',None,[i,C.POINTER(u)]),('glBindVertexArray',None,[u]),('glGenBuffers',None,[i,C.POINTER(u)]),('glBindBuffer',None,[u,u]),('glBufferData',None,[u,C.c_ssize_t,ptr,u]),('glEnableVertexAttribArray',None,[u]),('glVertexAttribPointer',None,[u,i,u,b,i,ptr]),('glGetUniformLocation',i,[u,C.c_char_p]),('glUniform1f',None,[i,f]),('glUniform3f',None,[i,f,f,f]),('glUniformMatrix4fv',None,[i,i,b,C.POINTER(f)]),('glViewport',None,[i,i,i,i]),('glClearColor',None,[f,f,f,f]),('glClear',None,[u]),('glEnable',None,[u]),('glDisable',None,[u]),('glDrawArrays',None,[u,i,i]),('glReadPixels',None,[i,i,i,i,u,u,ptr]),('glGetString',C.c_char_p,[u]),('glGetError',u,[])]:function(gl,name,result,args)
source=(root/'native/quest/src/main/cpp/vr_home.cpp').read_text()
def shader(kind,symbol):
 literal=re.search(r'GLuint '+symbol+r'=shader\([^,]+,("(?:[^"\\]|\\.)*")\)',source).group(1);text=json.loads(literal).encode();s=gl.glCreateShader(kind);values=(C.c_char_p*1)(text);gl.glShaderSource(s,1,values,None);gl.glCompileShader(s);ok=i();gl.glGetShaderiv(s,0x8B81,C.byref(ok))
 if not ok.value:
  buf=C.create_string_buffer(8192);gl.glGetShaderInfoLog(s,8192,None,buf);raise RuntimeError(buf.value.decode())
 return s
program=gl.glCreateProgram();gl.glAttachShader(program,shader(0x8B31,'vs'));gl.glAttachShader(program,shader(0x8B30,'fs'));gl.glLinkProgram(program);ok=i();gl.glGetProgramiv(program,0x8B82,C.byref(ok));
if not ok.value:
 buf=C.create_string_buffer(8192);gl.glGetProgramInfoLog(program,8192,None,buf);raise RuntimeError(buf.value.decode())
gl.glUseProgram(program)
vao=u();vbo=u();gl.glGenVertexArrays(1,C.byref(vao));gl.glGenBuffers(1,C.byref(vbo));gl.glBindVertexArray(vao);gl.glBindBuffer(0x8892,vbo);gl.glBufferData(0x8892,v.nbytes,v.ctypes.data,0x88E4);gl.glEnableVertexAttribArray(0);gl.glVertexAttribPointer(0,3,0x1406,0,24,None);gl.glEnableVertexAttribArray(1);gl.glVertexAttribPointer(1,3,0x1406,0,24,C.c_void_p(12))
eye=np.array([0.,.4,3.]);target=np.array([0.,-4.,-36.]);forward=(target-eye)/np.linalg.norm(target-eye);right=np.cross(forward,[0,1,0]);right/=np.linalg.norm(right);up=np.cross(right,forward);view=np.eye(4);view[0,:3]=right;view[1,:3]=up;view[2,:3]=-forward;view[:3,3]=-view[:3,:3]@eye
projection=np.zeros((4,4));scale=1/np.tan(np.deg2rad(67)/2);projection[0,0]=scale/(width/height);projection[1,1]=scale;projection[2,2]=-(data["farPlane"]+.05)/(data["farPlane"]-.05);projection[2,3]=-2*data["farPlane"]*.05/(data["farPlane"]-.05);projection[3,2]=-1;matrix=np.asarray((projection@view).T,dtype=np.float32).copy();gl.glUniformMatrix4fv(gl.glGetUniformLocation(program,b'vp'),1,0,matrix.ctypes.data_as(C.POINTER(f)));gl.glUniform3f(gl.glGetUniformLocation(program,b'eye'),*eye);gl.glUniform1f(gl.glGetUniformLocation(program,b'clock'),24)
def uniform(name,value):gl.glUniform1f(gl.glGetUniformLocation(program,name.encode()),value)
uniform("fogStart",data["fogStart"]);uniform("fogEnd",data["fogEnd"]);gl.glViewport(0,0,width,height);gl.glClearColor(.42,.62,.78,1);gl.glClear(0x4000|0x100);gl.glDisable(0x0B71);uniform('fogAmount',0);uniform('motion',0);uniform('water',0);uniform('blockDetail',0);gl.glDrawArrays(4,0,data['skyCount']);gl.glEnable(0x0B71);uniform('fogAmount',1);uniform('blockDetail',1);gl.glDrawArrays(4,data['skyCount'],data['landCount']);uniform('blockDetail',0);uniform('water',1);gl.glDrawArrays(4,data['skyCount']+data['landCount'],data['waterCount']);uniform('water',0);uniform('motion',1);gl.glDrawArrays(4,data['cloudFirst'],data['cloudCount']);pixels=np.empty((height,width,4),dtype=np.uint8);gl.glReadPixels(0,0,width,height,0x1908,0x1401,pixels.ctypes.data);assert gl.glGetError()==0
output=pathlib.Path(sys.argv[2]);output.parent.mkdir(parents=True,exist_ok=True);Image.fromarray(pixels[::-1]).save(output);print('Production GLES shaders and actual C++ mesh rendered:',gl.glGetString(0x1F01).decode(),output)
