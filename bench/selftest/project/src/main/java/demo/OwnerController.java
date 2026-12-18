package demo;

@RestController
@RequestMapping("/api/owners")
public class OwnerController {
  private final OwnerService service;

  public OwnerController(OwnerService service) {
    this.service = service;
  }

  @GetMapping("/{ownerId}/pets")
  public Object pets(int ownerId) {
    // service.noSuchMethod(); this comment must not count
    return service.findPets(ownerId);
  }
}
