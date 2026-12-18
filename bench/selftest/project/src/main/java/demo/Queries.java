package demo;

public final class Queries {
  public static final String BY_REVIEW = "select p from ProductReview p "
      + "left join fetch p.descriptions pd where p.id = ?1";
}
