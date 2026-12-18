package demo;

public interface OwnerRepository extends CrudRepository<Owner, Integer> {
  @Query("select o from Owner o where o.lastName like :name")
  Object findByName(String name);
}
