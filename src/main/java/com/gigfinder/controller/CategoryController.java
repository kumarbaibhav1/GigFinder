package com.gigfinder.controller;

import com.gigfinder.model.Category;
import com.gigfinder.model.SubCategory;
import com.gigfinder.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CategoryController {
    
    private final CategoryService categoryService;
    
    @GetMapping("/categories")
    public List<Category> getAllCategories() {
        return categoryService.findAll();
    }
    
    @GetMapping("/categories/{id}/subcategories")
    public List<SubCategory> getSubCategories(@PathVariable Long id) {
        return categoryService.findSubCategories(id);
    }
}
