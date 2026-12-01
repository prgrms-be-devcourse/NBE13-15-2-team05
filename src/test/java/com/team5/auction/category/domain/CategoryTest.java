package com.team5.auction.category.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.category.exception.CategoryErrorCode;
import com.team5.auction.common.exception.BusinessException;

class CategoryTest {

	@Test
	void 대분류는_부모가_없다() {
		Category root = Category.create("전자기기");

		assertThat(root.isRoot()).isTrue();
		assertThat(root.parentId()).isNull();
	}

	@Test
	void 대분류_아래에_소분류를_만든다() {
		Category root = Category.create("전자기기");
		ReflectionTestUtils.setField(root, "id", 1L);

		Category child = Category.createChild(root, "노트북");

		assertThat(child.isRoot()).isFalse();
		assertThat(child.parentId()).isEqualTo(1L);
	}

	@Test
	void 소분류_아래에는_만들_수_없다() {
		Category child = Category.createChild(Category.create("전자기기"), "노트북");

		assertThatThrownBy(() -> Category.createChild(child, "게이밍"))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(CategoryErrorCode.CATEGORY_DEPTH_EXCEEDED);
	}
}
