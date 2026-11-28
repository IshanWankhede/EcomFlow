package com.ecomflow.repository;

import java.util.List;

import com.ecomflow.model.Category;

public interface CategoryRepository {
    boolean addCategory(Category category);

    Category getCategoryById(int categoryId);

    boolean isCategoryNameTaken(String name);

    List<Category> getAllCategories();

    boolean removeCategory(int categoryId);
}
