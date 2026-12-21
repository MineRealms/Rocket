import cn.minerealms.ImmersiveAstra.catalog.ItemCatalog;
public class Catalog {
  public static void main(String[] args){
    for(var e: ItemCatalog.entries())System.out.printf("%s %s %s%n",e.page().titleKey(),e.id(),e.requires());
  }
}
