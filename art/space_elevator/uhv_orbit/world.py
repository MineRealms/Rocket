def kepler_world():
    w=bpy.data.worlds.new("KEPLER | Orbital Horizon")
    scene.world=w
    if not w.node_tree:
        w.use_nodes=True
    t=w.node_tree
    t.nodes.clear()
    rows={}
    def node(kind,x,**kw):
        a=t.nodes.new("ShaderNode"+kind)
        for k,v in kw.items():
            setattr(a,k,v)
        a.location=(x*235,rows.get(x,0))
        rows[x]=a.location.y-340
        return a
    def put(a,k,v):
        if hasattr(v,"is_output"):
            t.links.new(v,a.inputs[k])
        else:
            a.inputs[k].default_value=v
    def op(kind,*args,vec=False,clamp=False):
        x=1+max((round(v.node.location.x/235) for v in args
                 if hasattr(v,"is_output")),default=-1)
        a=node("VectorMath" if vec else "Math",x,operation=kind)
        if clamp:
            a.use_clamp=True
        for j,v in enumerate(args):
            put(a,"Scale" if kind=="SCALE" and j==1 else j,v)
        return a.outputs["Value" if kind=="DOT_PRODUCT" else 0]
    def V(k,*a): return op(k,*a,vec=True)
    def scale(a,k): return V("SCALE",a,k)
    def add(a,b): return V("ADD",a,b)
    def dot(a,b): return V("DOT_PRODUCT",a,b)
    def mul(a,b): return op("MULTIPLY",a,b)
    def sub(a,b): return op("SUBTRACT",a,b)
    def ramp(a,l,h):
        return op("MULTIPLY_ADD",a,1/(h-l),-l/(h-l),clamp=True)
    def blend(a,b,f):
        return add(a,scale(V("SUBTRACT",b,a),f))
    def noise(p,f,d,r=.59,col=False):
        a=node("TexNoise",round(p.node.location.x/235)+1,
               noise_dimensions='3D',normalize=True)
        for k,v in (("Vector",p),("Scale",f),("Detail",d),("Roughness",r)):
            put(a,k,v)
        rows[round(a.location.x/235)]-=240
        return a.outputs["Color" if col else "Fac"]

    cam=cams[0]
    q=cam.rotation_euler.to_quaternion()
    frame=cam.data.view_frame(scene=scene)
    x,y=[-.36*max(abs(p[j]/p.z) for p in frame) for j in (0,1)]
    radius=math.radians(27)
    co,si=math.cos(radius),math.sin(radius)
    center=q@(Vector((x,y,-1)).normalized()*co-
              Vector((0,1,y)).normalized()*si)
    ray=node("TexCoord",0).outputs["Generated"]
    mu=dot(ray,center)
    edge=sub(mu,co)
    disc=ramp(edge,-.000055,.000055)

    stars=node("TexVoronoi",1,voronoi_dimensions='3D',feature='F1')
    put(stars,"Vector",ray)
    put(stars,"Scale",106)
    put(stars,"Detail",0)
    spark=ramp(stars.outputs["Distance"],.034,.002)
    sky=add((.00065,.00135,.0032),scale((.48,.61,.81),spark))

    root=op("SQRT",op("MAXIMUM",0,sub(mul(mu,mu),co*co)))
    p=scale(V("SUBTRACT",scale(ray,sub(mu,root)),center),1/si)
    east=q@Vector((1,.13,.09)).normalized()
    wind=V("SUBTRACT",p,scale(east,mul(dot(east,p),.64)))
    flow=noise(p,3.7,4,.53,True)
    bent=add(wind,scale(V("SUBTRACT",flow,(.5,.5,.5)),.31))
    weather=noise(bent,6.8,5,.54)
    billow=noise(bent,37,5,.62)
    veil=noise(bent,128,3,.57)
    mass=op("ADD",mul(weather,.64),mul(billow,.36))
    clouds=mul(ramp(mass,.491,.602),ramp(veil,.31,.66))
    cirrus=mul(ramp(weather,.505,.61),ramp(billow,.48,.59))
    density=op("MULTIPLY_ADD",cirrus,.29,clouds,clamp=True)
    ocean=blend((.0018,.008,.026),(.005,.034,.084),
                ramp(noise(p,5,4),.31,.69))
    globe=blend(ocean,(.175,.235,.292),density)
    sun=q@Vector((-.67,.73,.13)).normalized()
    daylight=op("MULTIPLY_ADD",ramp(dot(p,sun),-.32,.88),.83,.17)
    globe=scale(globe,daylight)

    def falloff(v,k):
        return op("EXPONENT",mul(op("MAXIMUM",v,0),-k))
    outer=mul(falloff(sub(0,edge),510),falloff(edge,115))
    rim=falloff(op("ABSOLUTE",edge),2850)
    haze=mul(falloff(edge,52),disc)
    atmosphere=add(scale((.009,.065,.19),outer),
                   scale((.115,.39,.58),rim))
    atmosphere=add(atmosphere,scale((.006,.021,.052),haze))
    image=add(blend(sky,globe,disc),scale(atmosphere,daylight))

    end=round(image.node.location.x/235)+1
    fill=node("Background",end)
    put(fill,"Color",(.105,.143,.205,1))
    put(fill,"Strength",.58)
    view=node("Background",end)
    put(view,"Color",image)
    path=node("LightPath",end)
    mix=node("MixShader",end+1)
    put(mix,0,path.outputs["Is Camera Ray"])
    put(mix,1,fill.outputs[0])
    put(mix,2,view.outputs[0])
    put(node("OutputWorld",end+2),"Surface",mix.outputs[0])

kepler_world()
