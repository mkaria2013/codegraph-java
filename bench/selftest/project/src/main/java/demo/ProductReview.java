package demo;

@Entity
@Table(name = "PRODUCT_REVIEW")
public class ProductReview {
  @OneToMany(mappedBy = "review")
  private Set<ProductReviewDescription> descriptions;

  @ManyToMany
  @JoinTable(name = "REVIEW_TAG")
  private Set<Tag> tags;
}
