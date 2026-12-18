package demo;

public interface ReviewRepository extends JpaRepository<ProductReview, Long> {
  @Query("select p from ProductReview p left join fetch p.descriptions pd where p.id = ?1")
  List<ProductReview> findWithDescription(Long id);

  @Query(Queries.BY_REVIEW)
  List<ProductReview> findWithConstant(Long id);
}
