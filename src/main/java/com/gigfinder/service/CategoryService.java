package com.gigfinder.service;

import com.gigfinder.model.Category;
import com.gigfinder.model.SubCategory;
import com.gigfinder.repository.CategoryRepository;
import com.gigfinder.repository.SubCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * Service categories. They are read on almost every page and change only when an admin edits
 * them, so the lists are cached ("categories", "subcategories"; see spring.cache.* in
 * application.properties) and the whole cache is dropped after any change. Cached values are
 * Serializable so the same code works with a Redis cache.
 */
@Service
@RequiredArgsConstructor
public class CategoryService {

    public static final String CATEGORIES = "categories";
    public static final String SUBCATEGORIES = "subcategories";

    private final CategoryRepository categoryRepository;
    private final SubCategoryRepository subCategoryRepository;

    @Cacheable(CATEGORIES)
    public List<Category> findAll() {
        return List.copyOf(categoryRepository.findAll());
    }

    @Cacheable(value = SUBCATEGORIES, key = "#categoryId")
    public List<SubCategory> findSubCategories(Long categoryId) {
        return List.copyOf(subCategoryRepository.findByCategoryId(categoryId));
    }

    // No @Transactional on the writes: each repository call commits on its own, so the cache
    // is cleared only after the change is in the database, never before.

    @CacheEvict(value = {CATEGORIES, SUBCATEGORIES}, allEntries = true)
    public Category create(String name) {
        Category category = new Category();
        category.setName(name);
        return categoryRepository.save(category);
    }

    @CacheEvict(value = {CATEGORIES, SUBCATEGORIES}, allEntries = true)
    public Category rename(Long id, String name) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Category not found"));
        category.setName(name);
        return categoryRepository.save(category);
    }

    @CacheEvict(value = {CATEGORIES, SUBCATEGORIES}, allEntries = true)
    public void delete(Long id) {
        categoryRepository.deleteById(id);
    }
}
