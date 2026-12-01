package com.team5.auction.category.domain;

import org.jspecify.annotations.Nullable;

import com.team5.auction.category.exception.CategoryErrorCode;
import com.team5.auction.common.entity.BaseEntity;
import com.team5.auction.common.exception.BusinessException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 카테고리. 대분류·소분류 2단계다 (R-90). 담당: 포인트
 * 이름은 같은 부모 안에서만 중복될 수 없다 (R-94). MySQL unique는 null을 서로 다르게 보므로
 * 대분류(parent = null)끼리의 중복은 서비스에서 확인한다
 */
@Getter
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_category_parent_name", columnNames = {"parent_id", "name"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 50)
	private String name;

	/** 대분류면 null. 바꿀 수 없다 (R-95) */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "parent_id")
	private @Nullable Category parent;

	/** 대분류 생성 */
	public static Category create(String name) {
		Category category = new Category();
		category.name = name;
		return category;
	}

	/**
	 * 소분류 생성. 부모가 소분류면 CATEGORY_DEPTH_EXCEEDED (R-90).
	 * 부모에 경매가 달려 있는지(R-93)는 서비스에서 확인한다
	 */
	public static Category createChild(Category parent, String name) {
		if (!parent.isRoot()) {
			throw new BusinessException(CategoryErrorCode.CATEGORY_DEPTH_EXCEEDED);
		}
		Category category = create(name);
		category.parent = parent;
		return category;
	}

	public boolean isRoot() {
		return parent == null;
	}

	/** 부모 id. 대분류면 null. 지연 로딩이어도 getId()는 추가 조회가 없다 */
	public @Nullable Long parentId() {
		return parent == null ? null : parent.getId();
	}

	/* 운영자 카테고리 수정. 이름만 바꾼다 (R-95). 이름 중복검사는 서비스에서 */
	public void rename(String name) {
		this.name = name;
	}
}
