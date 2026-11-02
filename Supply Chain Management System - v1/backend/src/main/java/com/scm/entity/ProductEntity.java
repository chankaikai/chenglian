package com.scm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

@TableName("product")
public class ProductEntity {
  @TableId(type=IdType.AUTO) private Long id;
  private String code;
  private String name;
  private String category;
  private String unit;
  private BigDecimal purchasePrice;
  private BigDecimal salePrice;
  private BigDecimal safetyStock;
  private Integer status;
  public Long getId(){return id;} public void setId(Long id){this.id=id;}
  public String getCode(){return code;} public void setCode(String code){this.code=code;}
  public String getName(){return name;} public void setName(String name){this.name=name;}
  public String getCategory(){return category;} public void setCategory(String category){this.category=category;}
  public String getUnit(){return unit;} public void setUnit(String unit){this.unit=unit;}
  public BigDecimal getPurchasePrice(){return purchasePrice;} public void setPurchasePrice(BigDecimal purchasePrice){this.purchasePrice=purchasePrice;}
  public BigDecimal getSalePrice(){return salePrice;} public void setSalePrice(BigDecimal salePrice){this.salePrice=salePrice;}
  public BigDecimal getSafetyStock(){return safetyStock;} public void setSafetyStock(BigDecimal safetyStock){this.safetyStock=safetyStock;}
  public Integer getStatus(){return status;} public void setStatus(Integer status){this.status=status;}
}
