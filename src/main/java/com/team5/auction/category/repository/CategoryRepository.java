package com.team5.auction.category.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.team5.auction.category.domain.Category;
import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** 이름 중복은 같은 부모 안에서만 (R-94). 대분류끼리는 DB unique가 못 막아서 여기서 확인 (계약서 9.5) */
    boolean existsByParentIsNullAndName(String name);
    boolean existsByParentIdAndName(Long parentId, String name);
    boolean existsByParentIsNullAndNameAndIdNot(String name, Long id);
    boolean existsByParentIdAndNameAndIdNot(Long parentId, String name, Long id);

    @Query("select count(a) from Auction a where a.category.id = :categoryId")
    long countAuctionsByCategoryId(@Param("categoryId") Long categoryId);
    boolean existsByParentId(Long parentId);

    @Query("select c.id from Category c where c.parent.id = :parentId")
    List<Long> findIdsByParentId(@Param("parentId") Long parentId);

}
