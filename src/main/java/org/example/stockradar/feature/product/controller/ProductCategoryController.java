package org.example.stockradar.feature.product.controller;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.example.stockradar.feature.product.TrackedModel;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("product")
@RequiredArgsConstructor
public class ProductCategoryController {
    private static final Logger logger = LoggerFactory.getLogger(ProductCategoryController.class);

    @GetMapping("productCategory")
    public String productCategory(Model model) {
        logger.info("ProductCategory진입");
        model.addAttribute("trackedModels", TrackedModel.values());
        return "product/productCategory";
    }

}
