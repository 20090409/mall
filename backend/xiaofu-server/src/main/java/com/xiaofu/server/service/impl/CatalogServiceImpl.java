package com.xiaofu.server.service.impl;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.pojo.Views.*;
import com.xiaofu.server.config.AppProperties;
import com.xiaofu.server.cache.PublicCatalogCache;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.service.CatalogService;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.time.*;
import com.xiaofu.common.CurrentUser;
import static com.xiaofu.common.BusinessException.require;

@Service
public class CatalogServiceImpl implements CatalogService {
    public static final Set<String> STOCK=Set.of("库存充足","库存紧张","缺货");
    private static final TypeReference<List<School>> SCHOOL_LIST=new TypeReference<>(){};
    private static final TypeReference<List<ProductView>> PRODUCT_LIST=new TypeReference<>(){};
    private static final TypeReference<ProductView> PRODUCT=new TypeReference<>(){};
    private static final TypeReference<List<Bundle>> BUNDLE_LIST=new TypeReference<>(){};
    private static final TypeReference<Map<String,Object>> SETTINGS=new TypeReference<>(){};
    private final Repository repo;private final ObjectMapper json;private final AppProperties props;private final Clock clock;private final PublicCatalogCache publicCache;
    public CatalogServiceImpl(Repository repo,ObjectMapper json,AppProperties props,Clock clock,PublicCatalogCache publicCache){this.repo=repo;this.json=json;this.props=props;this.clock=clock;this.publicCache=publicCache;}
    public static boolean blank(String s){return s==null||s.isBlank();}
    public static boolean oneOf(String value,String... choices){return value!=null&&Arrays.asList(choices).contains(value);}
    public static void maxLength(String value,int max,String label){require(value==null||value.length()<=max,label+"最多"+max+"字");}
    public static boolean matches(String text,String keyword){return blank(keyword)||(text!=null&&text.toLowerCase(Locale.ROOT).contains(keyword.trim().toLowerCase(Locale.ROOT)));}
    public static BigDecimal money(BigDecimal value){require(value!=null&&value.signum()>=0&&value.scale()<=2&&value.compareTo(new BigDecimal("99999999.99"))<=0,"金额须为0至99999999.99且最多两位小数");return value.setScale(2);}
    public List<String> images(Product p){try{return json.readValue(p.getImageUrlsJson(),new TypeReference<List<String>>(){});}catch(Exception e){return List.of();}}
    public ProductView view(Product p){return view(p,repo.list(Sku.class,Map.of("product_id",p.getId())));}
    private ProductView view(Product p,List<Sku> skus){ProductView v=new ProductView();BeanUtils.copyProperties(p,v);v.setImageUrls(images(p));v.setSkus(skus.stream().sorted(Comparator.comparing(s->sizeKey(s.getSize()))).toList());return v;}
    private List<ProductView> views(List<Product> products){
        if(products.isEmpty())return List.of();
        List<String> ids=products.stream().map(Product::getId).toList();Map<String,List<Sku>> byProduct=new HashMap<>();
        for(int from=0;from<ids.size();from+=500)for(Sku sku:repo.listIn(Sku.class,"product_id",ids.subList(from,Math.min(from+500,ids.size()))))byProduct.computeIfAbsent(sku.getProductId(),ignored->new ArrayList<>()).add(sku);
        return products.stream().map(p->view(p,byProduct.getOrDefault(p.getId(),List.of()))).toList();
    }
    private String sizeKey(String s){return s.matches("\\d+")?"0"+"0".repeat(Math.max(0,40-s.length()))+s:"1"+s;}
    public boolean available(Product p){School school=p==null?null:repo.get(School.class,p.getSchoolId());return p!=null&&school!=null&&Boolean.TRUE.equals(school.getEnabled())&&"ON_SALE".equals(p.getSaleStatus())&&Boolean.TRUE.equals(p.getSizeConfirmed());}
    private boolean published(Product p){return "ON_SALE".equals(p.getSaleStatus())&&Boolean.TRUE.equals(p.getSizeConfirmed());}
    @Override public List<School> schools(String keyword,boolean publicOnly){
        List<School> schools=publicOnly?publicCache.get("schools",SCHOOL_LIST,()->repo.list(School.class).stream().filter(s->Boolean.TRUE.equals(s.getEnabled())).sorted(Comparator.comparing(s->s.getSortOrder()==null?0:s.getSortOrder())).toList()):repo.list(School.class);
        return schools.stream().filter(s->matches(s.getName()+s.getRegion(),keyword)).sorted(Comparator.comparing(s->s.getSortOrder()==null?0:s.getSortOrder())).toList();
    }
    @Override @Transactional public School saveSchool(String id,School body){
        require(body.getName()!=null&&!body.getName().isBlank()&&body.getName().length()<=160,"请填写学校名称，最多160字");
        maxLength(body.getRegion(),160,"地区");maxLength(body.getNote(),1000,"学校备注");
        require(repo.list(School.class).stream().noneMatch(s->!Objects.equals(id,s.getId())&&s.getName().equalsIgnoreCase(body.getName().trim())),"学校名称已存在");
        School school=id==null?new School():repo.lock(School.class,id);require(school!=null,"学校不存在");
        String imageUrl=body.getImageUrl()==null||body.getImageUrl().isBlank()?null:body.getImageUrl();
        require(imageUrl==null||imageUrl.matches("/uploads/[A-Za-z0-9_.-]+\\.(?i:jpg|jpeg|png|webp|gif)"),"学校照片须使用本地上传图片");
        school.setId(id==null?Repository.id():id);school.setName(body.getName().trim());school.setRegion(body.getRegion());school.setNote(body.getNote());school.setImageUrl(imageUrl);school.setSortOrder(body.getSortOrder()==null?0:body.getSortOrder());school.setEnabled(body.getEnabled()==null?true:body.getEnabled());school.setDemo(Boolean.TRUE.equals(body.getDemo()));
        if(id==null)repo.insert(school);else repo.update(school);publicCache.invalidateAfterCommit();return school;
    }
    @Override @Transactional public void deleteSchool(String id){
        require(repo.lock(School.class,id)!=null,"学校不存在");
        require(repo.list(Product.class,Map.of("school_id",id)).isEmpty()&&repo.list(Bundle.class,Map.of("school_id",id)).isEmpty()&&repo.list(Order.class,Map.of("school_id",id)).isEmpty(),"学校已有商品或订单，请改为停用");repo.delete(School.class,id);publicCache.invalidateAfterCommit();
    }
    @Override public List<ProductView> products(String schoolId,String category,String stage,String keyword,boolean publicOnly){
        if(publicOnly)require(!blank(schoolId),"请先选择学校");
        if(publicOnly){
            List<ProductView> products=publicCache.get("products:"+schoolId,PRODUCT_LIST,()->{
                School school=repo.get(School.class,schoolId);if(school==null||!Boolean.TRUE.equals(school.getEnabled()))return List.of();
                return views(repo.list(Product.class,Map.of("school_id",schoolId)).stream().filter(this::published).toList());
            });
            return products.stream().filter(p->blank(category)||"全部分类".equals(category)||category.equals(p.getCategory())).filter(p->blank(stage)||"全部学段".equals(stage)||stage.equals(p.getStage())).filter(p->matches(p.getName(),keyword)).toList();
        }
        return views(repo.list(Product.class,blank(schoolId)?Map.of():Map.of("school_id",schoolId)).stream().filter(p->blank(category)||"全部分类".equals(category)||category.equals(p.getCategory())).filter(p->blank(stage)||"全部学段".equals(stage)||stage.equals(p.getStage())).filter(p->matches(p.getName(),keyword)).toList());
    }
    @Override public ProductView product(String id,String schoolId,boolean publicOnly){
        if(publicOnly){require(!blank(schoolId),"请先选择学校");return publicCache.get("product:"+schoolId.length()+":"+schoolId+":"+id,PRODUCT,()->loadProduct(id,schoolId,true));}
        return loadProduct(id,schoolId,false);
    }
    private ProductView loadProduct(String id,String schoolId,boolean publicOnly){Product p=repo.get(Product.class,id);require(p!=null&&(blank(schoolId)||schoolId.equals(p.getSchoolId())),"商品不存在");require(!publicOnly||available(p),"商品未上架或学校已停用");return view(p);}
    @Override @Transactional public ProductView saveProduct(String id,ProductEdit body){
        require(!blank(body.getSchoolId()),"请先选择学校");School school=repo.lock(School.class,body.getSchoolId());require(school!=null,"学校不存在");
        Product p=id==null?new Product():repo.lock(Product.class,id);require(p!=null,"商品不存在");
        if(id!=null)require(p.getSchoolId().equals(body.getSchoolId()),"已有商品不可更换学校，请在目标学校新增商品");
        require(!blank(body.getName())&&body.getName().length()<=160,"请填写商品名称，最多160字");
        require(oneOf(body.getCategory(),"上衣","裤装","外套与内胆"),"商品分类不正确");require(oneOf(body.getPart(),"top","bottom","outer"),"商品部位不正确");
        require(oneOf(body.getStage(),"小学","中学","初中","通用","待确认"),"适用学段不正确");
        require(oneOf(body.getSaleStatus(),"DRAFT","ON_SALE","OFF_SALE"),"上下架状态不正确");maxLength(body.getDescription(),3000,"商品描述");
        List<String> urls=body.getImageUrls()==null?List.of():body.getImageUrls();require(urls.size()<=10,"最多10张商品图片");
        for(String url:urls)require(url!=null&&url.matches("/uploads/[A-Za-z0-9_.-]+\\.(?i:jpg|jpeg|png|webp|gif)"),"商品图片须使用本地上传图片");
        p.setId(id==null?Repository.id():id);p.setSchoolId(body.getSchoolId());p.setName(body.getName().trim());p.setCategory(body.getCategory());p.setStage(body.getStage());p.setPart(body.getPart());p.setDescription(body.getDescription());
        try{p.setImageUrlsJson(json.writeValueAsString(urls));}catch(Exception e){throw new IllegalStateException(e);}
        p.setSaleStatus(body.getSaleStatus());p.setSizeConfirmed(Boolean.TRUE.equals(body.getSizeConfirmed()));p.setSmallPrice(money(body.getSmallPrice()==null?BigDecimal.ZERO:body.getSmallPrice()));p.setLargePrice(money(body.getLargePrice()==null?BigDecimal.ZERO:body.getLargePrice()));
        if(id==null)repo.insert(p);else repo.update(p);
        if(body.getSkus()!=null)replaceSkus(p,body.getSkus());
        validateOnSale(p,school);publicCache.invalidateAfterCommit();return view(p);
    }
    @Override @Transactional public ProductView saveSkus(String id,SkuEdit body){
        Product p=repo.lock(Product.class,id);require(p!=null,"商品不存在");require(body.getSkus()!=null,"请提交尺码列表");replaceSkus(p,body.getSkus());p.setSizeConfirmed(Boolean.TRUE.equals(body.getSizeConfirmed()));validateOnSale(p,repo.get(School.class,p.getSchoolId()));repo.update(p);publicCache.invalidateAfterCommit();return view(p);
    }
    private void replaceSkus(Product p,List<Sku> items){
        require(items.size()<=100,"最多100个尺码");Set<String> sizes=new HashSet<>(),ids=new HashSet<>();List<Sku> old=repo.list(Sku.class,Map.of("product_id",p.getId()));
        for(Sku s:items){require(s!=null,"规格不能为空");require(!blank(s.getSize())&&s.getSize().length()<=40&&sizes.add(s.getSize().trim()),"尺码不能为空或重复");require(s.getStockStatus()!=null&&STOCK.contains(s.getStockStatus()),"库存状态只能选择库存充足、库存紧张或缺货");money(s.getPrice());
            if(!blank(s.getId())){Sku existing=repo.get(Sku.class,s.getId());require(existing!=null&&existing.getProductId().equals(p.getId())&&ids.add(s.getId()),"规格不属于当前商品或重复");}}
        // Order items retain complete snapshots and deliberately do not depend on mutable SKU rows.
        old.forEach(s->repo.delete(Sku.class,s.getId()));
        for(Sku deleted:old)if(items.stream().noneMatch(s->deleted.getId().equals(s.getId()))){StockChange audit=new StockChange();audit.setId(Repository.id());audit.setProductId(p.getId());audit.setSkuId(deleted.getId());audit.setSize(deleted.getSize());audit.setOldStatus(deleted.getStockStatus());audit.setNewStatus(null);audit.setOperatorId(CurrentUser.id());audit.setChangedAt(LocalDateTime.now(clock));repo.insert(audit);}
        for(Sku s:items){if(blank(s.getId()))s.setId(Repository.id());s.setProductId(p.getId());s.setSize(s.getSize().trim());s.setPrice(money(s.getPrice()));s.setEnabled(s.getEnabled()==null?true:s.getEnabled());repo.insert(s);
            String previous=old.stream().filter(x->x.getId().equals(s.getId())).map(Sku::getStockStatus).findFirst().orElse(null);
            if(!Objects.equals(previous,s.getStockStatus())){StockChange audit=new StockChange();audit.setId(Repository.id());audit.setProductId(p.getId());audit.setSkuId(s.getId());audit.setSize(s.getSize());audit.setOldStatus(previous);audit.setNewStatus(s.getStockStatus());audit.setOperatorId(CurrentUser.id());audit.setChangedAt(LocalDateTime.now(clock));repo.insert(audit);}
        }
    }
    private void validateOnSale(Product p,School school){
        if(!"ON_SALE".equals(p.getSaleStatus()))return;
        require(school!=null&&Boolean.TRUE.equals(school.getEnabled()),"学校已停用，不能上架");require(Boolean.TRUE.equals(p.getSizeConfirmed()),"请核对并确认可售尺码");require(!"待确认".equals(p.getStage()),"请确认适用学段");require(!images(p).isEmpty(),"请上传商品图片");
        List<Sku> skus=repo.list(Sku.class,Map.of("product_id",p.getId()));require(skus.stream().anyMatch(s->Boolean.TRUE.equals(s.getEnabled())),"至少启用一个尺码");require(skus.stream().filter(s->Boolean.TRUE.equals(s.getEnabled())).allMatch(s->s.getPrice().signum()>0),"启用尺码售价必须大于0");
    }
    @Override public List<Bundle> bundles(String schoolId,boolean publicOnly){
        if(!publicOnly)return repo.list(Bundle.class,blank(schoolId)?Map.of():Map.of("school_id",schoolId));
        require(!blank(schoolId),"请先选择学校");
        return publicCache.get("bundles:"+schoolId,BUNDLE_LIST,()->{
            School school=repo.get(School.class,schoolId);if(school==null||!Boolean.TRUE.equals(school.getEnabled()))return List.of();
            Set<String> available=new HashSet<>();repo.list(Product.class,Map.of("school_id",schoolId)).stream().filter(this::published).forEach(p->available.add(p.getId()));
            return repo.list(Bundle.class,Map.of("school_id",schoolId)).stream().filter(b->Boolean.TRUE.equals(b.getEnabled())&&available.contains(b.getTopProductId())&&available.contains(b.getBottomProductId())).toList();
        });
    }
    @Override @Transactional public Bundle saveBundle(String id,Bundle b){
        require(!blank(b.getName())&&b.getName().length()<=160,"请填写套装名称");require(repo.lock(School.class,b.getSchoolId())!=null,"学校不存在");Product top=repo.get(Product.class,b.getTopProductId()),bottom=repo.get(Product.class,b.getBottomProductId());
        require(top!=null&&bottom!=null&&b.getSchoolId().equals(top.getSchoolId())&&b.getSchoolId().equals(bottom.getSchoolId()),"上下装必须属于当前学校");require("top".equals(top.getPart())&&"bottom".equals(bottom.getPart()),"套装须分别选择上装和下装");if(id!=null)require(repo.lock(Bundle.class,id)!=null,"套装不存在");b.setId(id==null?Repository.id():id);b.setEnabled(b.getEnabled()==null?true:b.getEnabled());if(id==null)repo.insert(b);else repo.update(b);publicCache.invalidateAfterCommit();return b;
    }
    @Override @Transactional public void deleteBundle(String id){require(repo.lock(Bundle.class,id)!=null,"套装不存在");repo.delete(Bundle.class,id);publicCache.invalidateAfterCommit();}
    @Override public Map<String,String> upload(MultipartFile file){
        require(file!=null&&!file.isEmpty()&&file.getSize()<=5*1024*1024,"请选择不超过5MB的图片");
        try{
            byte[] bytes=file.getBytes();require(ImageIO.read(new ByteArrayInputStream(bytes))!=null,"文件不是有效图片");
            String original=file.getOriginalFilename()==null?"":file.getOriginalFilename();String ext=original.contains(".")?original.substring(original.lastIndexOf('.')+1).toLowerCase(Locale.ROOT):"";
            require(Set.of("jpg","jpeg","png","gif","webp").contains(ext),"仅支持JPG、PNG、GIF和WebP图片");
            Path dir=Paths.get(props.getUploadDir()).toAbsolutePath().normalize();Files.createDirectories(dir);String name=Repository.id()+"."+ext;bytes=resizeImage(bytes,ext);Files.write(dir.resolve(name),bytes,StandardOpenOption.CREATE_NEW);return Map.of("url","/uploads/"+name);
        }catch(IOException e){throw new com.xiaofu.common.BusinessException("图片保存失败，请检查本地存储目录");}
    }
    @Override public Map<String,String> uploadAvatar(MultipartFile file){
        require(file!=null&&!file.isEmpty()&&file.getSize()<=5*1024*1024,"请选择不超过5MB的图片");
        try{
            byte[] bytes=file.getBytes();
            String ext=detectImageExt(bytes);
            require(ext!=null,"文件不是有效图片（仅支持JPG、PNG、GIF、WebP）");
            Path dir=Paths.get(props.getUploadDir()).toAbsolutePath().normalize();Files.createDirectories(dir);String name=Repository.id()+"."+ext;bytes=resizeImage(bytes,ext);Files.write(dir.resolve(name),bytes,StandardOpenOption.CREATE_NEW);return Map.of("url","/uploads/"+name);
        }catch(IOException e){throw new com.xiaofu.common.BusinessException("图片保存失败，请检查本地存储目录");}
    }
    /** 大图压缩：最长边超过 1000px 时等比缩放，避免过大的图片拖慢加载或无法显示。 */
    private byte[] resizeImage(byte[] bytes,String ext){
        if(!"jpg".equals(ext)&&!"jpeg".equals(ext)&&!"png".equals(ext))return bytes;
        try{
            BufferedImage img=ImageIO.read(new ByteArrayInputStream(bytes));
            if(img==null)return bytes;
            int max=1000,w=img.getWidth(),h=img.getHeight();
            if(w<=max&&h<=max)return bytes;
            double scale=(double)max/Math.max(w,h);
            int nw=(int)Math.round(w*scale),nh=(int)Math.round(h*scale);
            int type=img.getType()==BufferedImage.TYPE_CUSTOM?BufferedImage.TYPE_INT_RGB:img.getType();
            BufferedImage resized=new BufferedImage(nw,nh,type);
            Graphics2D g=resized.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img,0,0,nw,nh,null);g.dispose();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            ImageIO.write(resized,"png".equals(ext)?"png":"jpeg",out);
            return out.toByteArray();
        }catch(IOException e){return bytes;}
    }
    /** 按文件头探测图片格式，兼容微信 chooseAvatar 返回的无扩展名临时文件。 */
    private String detectImageExt(byte[] b){
        if(b==null||b.length<4)return null;
        int b0=b[0]&0xFF,b1=b[1]&0xFF,b2=b[2]&0xFF,b3=b[3]&0xFF;
        if(b0==0xFF&&b1==0xD8)return "jpg";
        if(b0==0x89&&b1==0x50&&b2==0x4E&&b3==0x47)return "png";
        if(b0==0x47&&b1==0x49&&b2==0x46&&b3==0x38)return "gif";
        if(b0==0x52&&b1==0x49&&b2==0x46&&b3==0x46&&b.length>=12&&b[8]=='W'&&b[9]=='E'&&b[10]=='B'&&b[11]=='P')return "webp";
        return null;
    }
    @Override public Map<String,Object> settings(){return publicCache.get("settings",SETTINGS,this::loadSettings);}
    private Map<String,Object> loadSettings(){
        Setting s=repo.get(Setting.class,"main");Map<String,Object> map=new LinkedHashMap<>();map.put("storeName",s==null?"校服商城":s.getStoreName());map.put("notice",s==null?"请先选择学校，再核对款式和尺码。":s.getNotice());map.put("deliveryDescription",s==null?"配送及自提规则待商家确认":s.getDeliveryDescription());map.put("contactPhone",s==null?"":s.getContactPhone());map.put("afterSaleDescription",s==null?"请在订单中提交售后申请":s.getAfterSaleDescription());map.put("homeBanners",bannerList(s));map.put("paymentMode","MOCK");return map;
    }
    private List<String> bannerList(Setting s){if(s==null||s.getHomeBannersJson()==null||s.getHomeBannersJson().isBlank())return List.of();try{return json.readValue(s.getHomeBannersJson(),new TypeReference<List<String>>(){});}catch(Exception e){return List.of();}}
    @Override @Transactional public Map<String,Object> saveSettings(Setting body){require(!blank(body.getStoreName())&&body.getStoreName().length()<=160,"请填写店铺名称");maxLength(body.getNotice(),2000,"公告");maxLength(body.getDeliveryDescription(),2000,"配送说明");maxLength(body.getContactPhone(),100,"联系电话");maxLength(body.getAfterSaleDescription(),2000,"售后说明");require(body.getHomeBanners()==null||body.getHomeBanners().size()<=10,"首页轮播图最多10张");List<String> banners=body.getHomeBanners()==null?List.of():body.getHomeBanners().stream().filter(u->u!=null&&!u.isBlank()).toList();for(String u:banners)require(u.matches("/uploads/[A-Za-z0-9_.-]+\\.(?i:jpg|jpeg|png|webp|gif)"),"轮播图须使用本地上传图片");try{body.setHomeBannersJson(json.writeValueAsString(banners));}catch(Exception e){throw new IllegalStateException(e);}body.setHomeBanners(null);body.setId("main");if(repo.get(Setting.class,"main")==null)repo.insert(body);else repo.update(body);publicCache.invalidateAfterCommit();return loadSettings();}
}
