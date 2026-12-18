package demo;

@RestController
@RequestMapping(Consts.RPC_PREFIX)
public class RpcController {
  @GetMapping("/oneway/{id}")
  public Object oneway(int id) {
    return null;
  }
}
