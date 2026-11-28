package com.ecomflow.repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ecomflow.model.Category;

public class InMemoryCategoryRepository implements CategoryRepository {
    private final Map<Integer, Category> categoriesById = new HashMap<>();
    private final Set<String> usedCategoryNames = new HashSet<>();
    private int nextCategoryId = 101;

    @Override
    public boolean addCategory(Category category) {
        if (category == null || category.getName() == null) return false;
        if (category.getCategoryId() <= 0) {
            while (categoriesById.containsKey(nextCategoryId)) {
                nextCategoryId++;
            }
            category.assignCategoryIdFromRepository(nextCategoryId++);
        } else {
            nextCategoryId = Math.max(nextCategoryId, category.getCategoryId() + 1);
        }
        String key = category.getName().toLowerCase().trim();
        categoriesById.put(category.getCategoryId(), category);
        usedCategoryNames.add(key);
        return true;
    }

    @Override
    public Category getCategoryById(int categoryId) {
        return categoriesById.get(categoryId);
    }

    @Override
    public boolean isCategoryNameTaken(String name) {
        if (name == null) return false;
        return usedCategoryNames.contains(name.toLowerCase().trim());
    }

    @Override
    public List<Category> getAllCategories() {
        return new ArrayList<>(categoriesById.values());
    }

    @Override
    public boolean removeCategory(int categoryId) {
        Category category = categoriesById.remove(categoryId);
        if (category != null && category.getName() != null) {
            usedCategoryNames.remove(category.getName().toLowerCase().trim());
            return true;
        }
        return false;
    }
}
