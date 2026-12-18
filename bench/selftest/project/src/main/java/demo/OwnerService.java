package demo;

@Service
public class OwnerService {
  private final OwnerRepository repo;

  public OwnerService(OwnerRepository repo) {
    this.repo = repo;
  }

  public Object findPets(int id) {
    return repo.findById(id);
  }

  public Object other() {
    return new Object();
  }
}
