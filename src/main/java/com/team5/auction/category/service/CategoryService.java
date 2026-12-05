package com.team5.auction.category.service;

import com.team5.auction.category.domain.Category;
import com.team5.auction.category.dto.CategoryCreateResponse;
import com.team5.auction.category.dto.CategoryResponse;
import com.team5.auction.category.dto.CategoryTreeResponse;
import com.team5.auction.category.exception.CategoryErrorCode;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.common.exception.BusinessException;
import lombok.RequiredArgsConstructor ;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List ;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public Category getById(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND));
    }

    /** 경매 등록·수정용 (R-91, 계약서 9.5). 없으면 CATEGORY_NOT_FOUND, 하위가 있으면 CATEGORY_NOT_LEAF */
    public Category getLeafOrThrow(Long categoryId) {
        Category category = getById(categoryId);
        if (categoryRepository.existsByParentId(categoryId)) {
            throw new BusinessException(CategoryErrorCode.CATEGORY_NOT_LEAF);
        }
        return category;
    }

    /** 경매 목록 조회용 (R-92, 계약서 9.5). 대분류면 자신 + 소분류 id, 소분류면 자신만 */
    public List<Long> getSelfAndChildIds(Long categoryId) {
        List<Long> ids = new ArrayList<>();
        ids.add(categoryId);
        ids.addAll(categoryRepository.findIdsByParentId(categoryId));
        return ids;
    }

    /** 카테고리 목록 (R-96). 대분류마다 소분류를 children에 담는다. 둘 다 id순 */
    public List<CategoryTreeResponse> getAll() {
        List<Category> categories = categoryRepository.findAll(Sort.by("id"));
        return categories.stream()
                .filter(Category::isRoot)
                .map(root -> CategoryTreeResponse.of(root, categories.stream()
                        .filter(category -> root.getId().equals(category.parentId()))
                        .map(CategoryResponse::from)
                        .toList()))
                .toList();
    }

    /* 운영자 카테고리 등록. parentId가 없으면 대분류, 있으면 그 아래 소분류 (R-90, R-93, R-94) */
    @Transactional
    public CategoryCreateResponse create(String name, Long parentId) {
        String trimmed = name.strip();
        if (parentId == null) {
            if (categoryRepository.existsByParentIsNullAndName(trimmed)) {
                throw new BusinessException(CategoryErrorCode.CATEGORY_NAME_DUPLICATED);
            }
            return CategoryCreateResponse.from(categoryRepository.save(Category.create(trimmed)));
        }
        Category parent = getById(parentId);                     // 없으면 CATEGORY_NOT_FOUND
        Category child = Category.createChild(parent, trimmed);  // 부모가 소분류면 CATEGORY_DEPTH_EXCEEDED (R-90)
        if (categoryRepository.countAuctionsByCategoryId(parentId) > 0) {
            throw new BusinessException(CategoryErrorCode.CATEGORY_HAS_AUCTIONS);  // R-93
        }
        if (categoryRepository.existsByParentIdAndName(parentId, trimmed)) {
            throw new BusinessException(CategoryErrorCode.CATEGORY_NAME_DUPLICATED);
        }
        return CategoryCreateResponse.from(categoryRepository.save(child));
    }

    /* 운영자 카테고리 이름 수정. 이름 앞뒤 공백을 지우고, 같은 부모 안에서 다른 카테고리가 쓰는 이름이면 CATEGORY_NAME_DUPLICATED (R-94) */
    @Transactional
    public CategoryResponse update(Long id, String name) {
        String trimmed = name.strip();
        Category category = getById(id);
        Long parentId = category.parentId();
        boolean duplicated = (parentId == null)
                ? categoryRepository.existsByParentIsNullAndNameAndIdNot(trimmed, id)
                : categoryRepository.existsByParentIdAndNameAndIdNot(parentId, trimmed, id);
        if (duplicated) {
            throw new BusinessException(CategoryErrorCode.CATEGORY_NAME_DUPLICATED);
        }
        category.rename(trimmed);
        return CategoryResponse.from(category);
    }

    /* 운영자 카테고리 삭제. 경매가 달려 있으면 CATEGORY_IN_USE, 하위 카테고리가 있으면 CATEGORY_HAS_CHILDREN (R-64) */
    @Transactional
    public void delete(Long id) {
        Category category = getById(id);
        if (categoryRepository.countAuctionsByCategoryId(id) > 0) {
            throw new BusinessException(CategoryErrorCode.CATEGORY_IN_USE);
        }
        if (categoryRepository.existsByParentId(id)) {
            throw new BusinessException(CategoryErrorCode.CATEGORY_HAS_CHILDREN);
        }
        categoryRepository.delete(category);
    }
}
