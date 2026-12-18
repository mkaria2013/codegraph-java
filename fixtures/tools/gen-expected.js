// Builds fixtures/shop-app.expected.json from fixtures/shop-app sources.
// Facts come from DESIGN.md rules, never from extractor output. Run: node fixtures/tools/gen-expected.js
// '@' in an id stands for 'com.acme.shop.'. Line numbers are found by a unique marker text in the file.
const fs = require('fs');
const path = require('path');
const ROOT = path.join(__dirname, '..', 'shop-app');
const P = 'com.acme.shop.';
const SRC = 'src/main/java/com/acme/shop/';
const TST = 'src/test/java/com/acme/shop/';
const x = s => s.replace(/@/g, P);

const nodes = [], edges = [], fEdges = [], fNodes = [], notes = [];
const fileCache = {};
const lines = f => fileCache[f] || (fileCache[f] = fs.readFileSync(path.join(ROOT, f), 'utf8').split(/\r?\n/));
function lineOf(f, marker, nth) {
  const hits = [];
  lines(f).forEach((l, i) => { if (l.includes(marker)) hits.push(i + 1); });
  if (hits.length === 0) throw new Error(`marker not found: ${f} :: ${marker}`);
  if (nth === undefined && hits.length > 1) throw new Error(`marker not unique: ${f} :: ${marker} -> ${hits}`);
  return hits[nth || 0];
}
const pkgOf = f => (lines(f).find(l => l.startsWith('package ')) || '').replace(/^package\s+|;.*$/g, '');

const LAYER = {};
const setLayer = (layer, ...types) => types.forEach(t => LAYER[x(t)] = layer);
setLayer('Model', '@common.BaseEntity', '@common.Address', '@order.Order', '@order.OrderLine', '@order.OrderSummary', '@order.OrderDto',
  '@customer.Customer', '@customer.LegacyCustomerNote', '@catalog.Product', '@catalog.Category');
setLayer('Api', '@order.OrderController', '@customer.CustomerController');
setLayer('Controller', '@web.HomeController');
setLayer('Service', '@order.OrderServiceImpl', '@customer.CustomerServiceImpl', '@catalog.ProductService');
setLayer('Repository', '@order.OrderRepository', '@customer.CustomerRepository', '@catalog.ProductRepository',
  '@dao.ReportDao', '@dao.StockDao', '@dao.LegacyOrderDao');
setLayer('Manager', '@jobs.ReportJob', '@jobs.OrderEventListener');
setLayer('Other', '@common.ApiPaths', '@util.Strings', '@util.Fmt');
setLayer('Test', '@order.OrderServiceTest', '@order.OrderControllerTest', '@customer.CustomerServiceTest');

function N(file, kind, id, marker, o = {}) {
  id = x(id);
  let cls, name;
  if (kind === 'Type' || kind === 'Enum') { cls = id; name = id.slice(id.lastIndexOf('.') + 1); }
  else if (kind === 'Method') {
    const head = id.slice(0, id.indexOf('('));
    if (head.endsWith('..ctor')) { cls = head.slice(0, -6); name = '.ctor'; }
    else { cls = head.slice(0, head.lastIndexOf('.')); name = head.slice(head.lastIndexOf('.') + 1); }
  } else { cls = id.slice(0, id.lastIndexOf('.')); name = id.slice(id.lastIndexOf('.') + 1); }
  const n = { id, kind, name, cls, ns: pkgOf(file), file, line: lineOf(file, marker, o.nth) };
  const layer = o.layer !== undefined ? o.layer : LAYER[cls];
  if (layer) n.layer = layer;
  n.route = o.route === undefined ? null : o.route;
  n.role = o.role === undefined ? null : o.role;
  if (o.summary !== undefined) n.summary = o.summary;
  if (o.open) n.open = o.open;
  nodes.push(n);
  return n;
}
const T = (f, id, m, o) => N(f, 'Type', id, m, o);
const M = (f, id, m, o) => N(f, 'Method', id, m, o);
const F = (f, id, m, o) => N(f, 'Field', id, m, o);
const E = (from, to, type, open) => { const e = { from: x(from), to: x(to), type }; if (open) e.open = open; edges.push(e); };
const NE = (from, to, type, why, open) => { const e = { from: x(from), to: x(to), type, why }; if (open) e.open = open; fEdges.push(e); };
const NN = (id, why, open) => { const e = { id: x(id), why }; if (open) e.open = open; fNodes.push(e); };

// ---------- common
let f = SRC + 'common/BaseEntity.java';
T(f, '@common.BaseEntity', 'public abstract class BaseEntity');
F(f, '@common.BaseEntity.id', 'private Long id;');
M(f, '@common.BaseEntity.getId()', 'public Long getId()');
f = SRC + 'common/Address.java';
T(f, '@common.Address', 'public class Address');
F(f, '@common.Address.city', 'private String city;');
M(f, '@common.Address.getCity()', 'public String getCity()');
f = SRC + 'common/ApiPaths.java';
T(f, '@common.ApiPaths', 'public final class ApiPaths');
N(f, 'Constant', '@common.ApiPaths.RECENT', 'public static final String RECENT');
M(f, '@common.ApiPaths..ctor()', 'private ApiPaths()');
f = SRC + 'common/AbstractCrudService.java';
T(f, '@common.AbstractCrudService', 'public abstract class AbstractCrudService');
M(f, '@common.AbstractCrudService.repository()', 'protected abstract JpaRepository<T, Long> repository()');
M(f, '@common.AbstractCrudService.label()', 'protected abstract String label()');
M(f, '@common.AbstractCrudService.require(java.lang.Long)', 'public T require(Long id)');
f = SRC + 'util/Strings.java';
T(f, '@util.Strings', 'public final class Strings');
M(f, '@util.Strings..ctor()', 'private Strings()');
M(f, '@util.Strings.join(java.lang.String,java.lang.String[])', 'public static String join');
M(f, '@util.Strings.blank(int)', 'public static <T> List<T> blank');
f = SRC + 'util/Fmt.java';
T(f, '@util.Fmt', 'public final class Fmt');
M(f, '@util.Fmt..ctor()', 'private Fmt()');
M(f, '@util.Fmt.of(@order.Order)', 'of(Order order)');
M(f, '@util.Fmt.of(@customer.Customer)', 'of(Customer customer)');
M(f, '@util.Fmt.of(int)', 'of(int amount)');

// ---------- order
f = SRC + 'order/OrderStatus.java';
N(f, 'Enum', '@order.OrderStatus', 'public enum OrderStatus');
N(f, 'EnumMember', '@order.OrderStatus.OPEN', 'OPEN(false)');
N(f, 'EnumMember', '@order.OrderStatus.CLOSED', 'CLOSED(true)');
F(f, '@order.OrderStatus.terminal', 'private final boolean terminal;');
M(f, '@order.OrderStatus..ctor(boolean)', 'OrderStatus(boolean terminal)');
M(f, '@order.OrderStatus.isTerminal()', 'public boolean isTerminal()');
f = SRC + 'order/Order.java';
T(f, '@order.Order', 'public class Order extends');
F(f, '@order.Order.status', 'private OrderStatus status');
F(f, '@order.Order.customer', 'private Customer customer;');
F(f, '@order.Order.lines', 'private List<OrderLine> lines');
F(f, '@order.Order.shipTo', 'private Address shipTo;');
M(f, '@order.Order.getStatus()', 'public OrderStatus getStatus()');
M(f, '@order.Order.setStatus(@order.OrderStatus)', 'public void setStatus');
M(f, '@order.Order.getCustomer()', 'public Customer getCustomer()');
M(f, '@order.Order.getLines()', 'public List<OrderLine> getLines()');
f = SRC + 'order/OrderLine.java';
T(f, '@order.OrderLine', 'public class OrderLine');
F(f, '@order.OrderLine.order', 'private Order order;');
F(f, '@order.OrderLine.product', 'private Product product;');
F(f, '@order.OrderLine.quantity', 'private int quantity;');
F(f, '@order.OrderLine.price', 'private BigDecimal price;');
M(f, '@order.OrderLine.getPrice()', 'public BigDecimal getPrice()');
f = SRC + 'order/OrderSummary.java';
T(f, '@order.OrderSummary', 'public record OrderSummary');
for (const c of ['id', 'status', 'total']) N(f, 'Property', '@order.OrderSummary.' + c, 'public record OrderSummary');
f = SRC + 'order/OrderDto.java';
T(f, '@order.OrderDto', 'public class OrderDto');
F(f, '@order.OrderDto.id', 'private Long id;');
F(f, '@order.OrderDto.status', 'private String status;');
F(f, '@order.OrderDto.total', 'private BigDecimal total;');
M(f, '@order.OrderDto.of(@order.Order)', 'public static OrderDto of');
f = SRC + 'order/OrderNotifier.java';
T(f, '@order.OrderNotifier', 'public class OrderNotifier');
M(f, '@order.OrderNotifier.notifyCreated(@order.Order)', 'public void notifyCreated');
f = SRC + 'order/OrderRepository.java';
T(f, '@order.OrderRepository', 'public interface OrderRepository');
M(f, '@order.OrderRepository.findByCustomerEmail(java.lang.String)', 'List<Order> findByCustomerEmail');
M(f, '@order.OrderRepository.countByStatus(@order.OrderStatus)', 'long countByStatus');
M(f, '@order.OrderRepository.deleteByStatus(@order.OrderStatus)', 'void deleteByStatus');
M(f, '@order.OrderRepository.findOpen(@order.OrderStatus)', 'List<Order> findOpen');
M(f, '@order.OrderRepository.updateStatus(java.lang.Long,@order.OrderStatus)', 'int updateStatus');
M(f, '@order.OrderRepository.nativeByEmail(java.lang.String)', 'List<Order> nativeByEmail');
M(f, '@order.OrderRepository.calcTotal(java.lang.Long)', 'BigDecimal calcTotal');
f = SRC + 'order/OrderService.java';
T(f, '@order.OrderService', 'public interface OrderService');
M(f, '@order.OrderService.find(java.lang.Long)', 'Order find(Long id);', { summary: 'Finds one order by id.', open: 'OP-summary' });
M(f, '@order.OrderService.find(java.lang.String)', 'Order find(String ref);');
M(f, '@order.OrderService.create(@order.Order)', 'Order create(Order order);');
M(f, '@order.OrderService.remove(java.lang.Long)', 'void remove(Long id);');
M(f, '@order.OrderService.byEmail(java.lang.String)', 'List<Order> byEmail(String email);');
M(f, '@order.OrderService.byEmailNative(java.lang.String)', 'List<Order> byEmailNative(String email);');
M(f, '@order.OrderService.open()', 'List<Order> open();');
M(f, '@order.OrderService.countOpen()', 'long countOpen();');
M(f, '@order.OrderService.purge()', 'void purge();');
M(f, '@order.OrderService.recent()', 'List<Order> recent();');
M(f, '@order.OrderService.totalOf(java.lang.Long)', 'BigDecimal totalOf(Long id);');
M(f, '@order.OrderService.close(java.lang.Long)', 'int close(Long id);');
M(f, '@order.OrderService.describe(@order.Order)', 'String describe(Order order);');
M(f, '@order.OrderService.summaries()', 'List<OrderSummary> summaries();');
M(f, '@order.OrderService.broadcast()', 'void broadcast();');
f = SRC + 'order/OrderServiceImpl.java';
const IMPL = '@order.OrderServiceImpl';
T(f, IMPL, 'public class OrderServiceImpl');
F(f, IMPL + '.orderRepository', 'private final OrderRepository orderRepository;');
F(f, IMPL + '.customerService', 'private final CustomerService customerService;');
F(f, IMPL + '.notifier', 'private OrderNotifier notifier;');
M(f, IMPL + '..ctor(@order.OrderRepository,@customer.CustomerService)', 'public OrderServiceImpl(');
const implSigs = [
  ['find(java.lang.Long)', 'public Order find(Long id)'], ['find(java.lang.String)', 'public Order find(String ref)'],
  ['create(@order.Order)', 'public Order create'], ['remove(java.lang.Long)', 'public void remove'],
  ['byEmail(java.lang.String)', 'public List<Order> byEmail('], ['byEmailNative(java.lang.String)', 'public List<Order> byEmailNative'],
  ['open()', 'public List<Order> open()'], ['countOpen()', 'public long countOpen()'], ['purge()', 'public void purge()'],
  ['recent()', 'public List<Order> recent()'], ['totalOf(java.lang.Long)', 'public BigDecimal totalOf'],
  ['close(java.lang.Long)', 'public int close'], ['describe(@order.Order)', 'public String describe'],
  ['summaries()', 'public List<OrderSummary> summaries()'], ['broadcast()', 'public void broadcast()'],
];
for (const [sig, m] of implSigs) M(f, IMPL + '.' + sig, m);
M(f, IMPL + '.toSummary(@order.Order)', 'private OrderSummary toSummary');
T(f, IMPL + '.Totals', 'static class Totals');
F(f, IMPL + '.Totals.sum', 'private BigDecimal sum = ');
M(f, IMPL + '.Totals.add(java.math.BigDecimal)', 'void add(BigDecimal');
M(f, IMPL + '.Totals.sum()', 'BigDecimal sum() {');
f = SRC + 'order/OrderController.java';
const OC = '@order.OrderController';
T(f, OC, 'public class OrderController', { role: 'Controller' });
F(f, OC + '.orderService', 'private final OrderService orderService;');
M(f, OC + '..ctor(@order.OrderService)', 'public OrderController(');
M(f, OC + '.get(java.lang.Long)', 'public OrderDto get(', { route: '/api/orders/{id}' });
M(f, OC + '.getByRef(java.lang.String)', 'public OrderDto getByRef', { route: '/api/orders/by-ref/{ref}' });
M(f, OC + '.recent()', 'public List<OrderDto> recent()', { route: '/api/orders/recent', open: 'OP-const-route' });
M(f, OC + '.search(java.lang.String)', 'public List<Order> search', { route: '/api/orders/search' });
M(f, OC + '.total(java.lang.Long)', 'public BigDecimal total', { route: '/api/orders/{id}/total' });
M(f, OC + '.create(@order.Order)', 'public ResponseEntity<OrderDto> create', { route: '/api/orders' });
M(f, OC + '.delete(java.lang.Long)', 'public void delete', { route: '/api/orders/{id}' });

// ---------- customer
f = SRC + 'customer/Customer.java';
T(f, '@customer.Customer', 'public class Customer extends');
F(f, '@customer.Customer.email', 'private String email;');
F(f, '@customer.Customer.lastSeen', 'private Instant lastSeen;');
F(f, '@customer.Customer.orders', 'private List<Order> orders');
f = SRC + 'customer/LegacyCustomerNote.java';
T(f, '@customer.LegacyCustomerNote', 'public class LegacyCustomerNote');
F(f, '@customer.LegacyCustomerNote.id', 'private Long id;');
F(f, '@customer.LegacyCustomerNote.text', 'private String text;');
M(f, '@customer.LegacyCustomerNote.getText()', 'public String getText()');
f = SRC + 'customer/CustomerRepository.java';
T(f, '@customer.CustomerRepository', 'public interface CustomerRepository');
M(f, '@customer.CustomerRepository.findByEmail(java.lang.String)', 'Optional<Customer> findByEmail');
f = SRC + 'customer/CustomerService.java';
T(f, '@customer.CustomerService', 'public interface CustomerService');
M(f, '@customer.CustomerService.find(java.lang.Long)', 'Customer find(Long id);');
M(f, '@customer.CustomerService.register(java.lang.String)', 'Customer register(String email);');
M(f, '@customer.CustomerService.touch(java.lang.Long)', 'Customer touch(Long id);');
M(f, '@customer.CustomerService.exists(java.lang.String)', 'boolean exists(String email);');
f = SRC + 'customer/CustomerServiceImpl.java';
const CI = '@customer.CustomerServiceImpl';
T(f, CI, 'public class CustomerServiceImpl');
F(f, CI + '.customerRepository', 'private final CustomerRepository customerRepository;');
M(f, CI + '.find(java.lang.Long)', 'public Customer find');
M(f, CI + '.register(java.lang.String)', 'public Customer register');
M(f, CI + '.touch(java.lang.Long)', 'public Customer touch');
M(f, CI + '.exists(java.lang.String)', 'public boolean exists');
f = SRC + 'customer/CustomerApi.java';
T(f, '@customer.CustomerApi', 'public interface CustomerApi');
M(f, '@customer.CustomerApi.get(java.lang.Long)', 'Customer get(');
M(f, '@customer.CustomerApi.register(java.lang.String)', 'Customer register(');
f = SRC + 'customer/CustomerController.java';
const CC = '@customer.CustomerController';
T(f, CC, 'public class CustomerController', { role: 'Controller' });
F(f, CC + '.customerService', 'private final CustomerService customerService;');
M(f, CC + '..ctor(@customer.CustomerService)', 'public CustomerController(');
M(f, CC + '.get(java.lang.Long)', 'public Customer get', { route: '/api/customers/{id}', open: 'OP-iface-route' });
M(f, CC + '.register(java.lang.String)', 'public Customer register', { route: '/api/customers', open: 'OP-iface-route' });

// ---------- catalog
f = SRC + 'catalog/Product.java';
T(f, '@catalog.Product', 'public class Product extends');
F(f, '@catalog.Product.sku', 'private String sku;');
F(f, '@catalog.Product.categories', 'private Set<Category> categories');
M(f, '@catalog.Product.getSku()', 'public String getSku()');
f = SRC + 'catalog/Category.java';
T(f, '@catalog.Category', 'public class Category extends');
F(f, '@catalog.Category.name', 'private String name;');
F(f, '@catalog.Category.products', 'private Set<Product> products');
f = SRC + 'catalog/ProductRepository.java';
T(f, '@catalog.ProductRepository', 'public interface ProductRepository');
M(f, '@catalog.ProductRepository.findBySku(java.lang.String)', 'Optional<Product> findBySku');
f = SRC + 'catalog/ProductService.java';
const PS = '@catalog.ProductService';
T(f, PS, 'public class ProductService');
F(f, PS + '.productRepository', 'private final ProductRepository productRepository;');
M(f, PS + '..ctor(@catalog.ProductRepository)', 'public ProductService(');
M(f, PS + '.repository()', 'protected JpaRepository<Product, Long> repository()');
M(f, PS + '.label()', 'protected String label()');
M(f, PS + '.require(java.lang.Long)', 'public Product require');
M(f, PS + '.bySku(java.lang.String)', 'public Product bySku');

// ---------- web, jobs
f = SRC + 'web/HomeController.java';
const HC = '@web.HomeController';
T(f, HC, 'public class HomeController', { role: 'Controller' });
F(f, HC + '.orderService', 'private final OrderService orderService;');
M(f, HC + '..ctor(@order.OrderService)', 'public HomeController(');
M(f, HC + '.home()', 'public String home()', { route: '/' });
M(f, HC + '.orders()', 'public String orders()', { route: '/orders' });
f = SRC + 'jobs/ReportJob.java';
T(f, '@jobs.ReportJob', 'public class ReportJob');
M(f, '@jobs.ReportJob.nightly()', 'public void nightly()', { role: 'Scheduled' });
f = SRC + 'jobs/OrderEventListener.java';
T(f, '@jobs.OrderEventListener', 'public class OrderEventListener');
M(f, '@jobs.OrderEventListener.onMessage(java.lang.String)', 'public void onMessage', { role: 'Listener' });
M(f, '@jobs.OrderEventListener.onSummary(@order.OrderSummary)', 'public void onSummary', { role: 'Listener' });
f = SRC + 'jobs/StartupRunner.java';
T(f, '@jobs.StartupRunner', 'public class StartupRunner');
M(f, '@jobs.StartupRunner.run(java.lang.String[])', 'public void run(String... args)', { role: 'Runner' });
f = SRC + 'ShopApplication.java';
T(f, '@ShopApplication', 'public class ShopApplication');
M(f, '@ShopApplication.main(java.lang.String[])', 'public static void main');

// ---------- dao
f = SRC + 'dao/ReportDao.java';
const RD = '@dao.ReportDao';
T(f, RD, 'public class ReportDao');
N(f, 'Constant', RD + '.CUSTOMER_SQL', 'private static final String CUSTOMER_SQL');
F(f, RD + '.jdbc', 'private final JdbcTemplate jdbc;');
for (const [s, m] of [['countOrders(java.lang.String)', 'public int countOrders'], ['customerByEmail(java.lang.String)', 'customerByEmail('],
  ['orderOwners()', 'orderOwners()'], ['addLine(java.lang.Long,java.lang.Long)', 'public void addLine'],
  ['closeOrder(java.lang.Long)', 'public void closeOrder'], ['audit(java.lang.String)', 'public void audit'],
  ['dump(java.lang.String)', 'dump(String table)']]) M(f, RD + '.' + s, m);
f = SRC + 'dao/StockDao.java';
T(f, '@dao.StockDao', 'public class StockDao');
F(f, '@dao.StockDao.jdbc', 'private final JdbcTemplate jdbc;');
M(f, '@dao.StockDao.purge(int)', 'public void purge(int days)');
M(f, '@dao.StockDao.recalc(java.lang.Long)', 'public void recalc(Long productId)');
f = SRC + 'dao/LegacyOrderDao.java';
const LD = '@dao.LegacyOrderDao';
T(f, LD, 'public class LegacyOrderDao');
F(f, LD + '.em', 'private EntityManager em;');
M(f, LD + '.save(@order.Order)', 'public void save');
M(f, LD + '.load(java.lang.Long)', 'public Order load');
M(f, LD + '.customers()', 'public List<Customer> customers()');
M(f, LD + '.activeProducts()', 'public List<Product> activeProducts()');
M(f, LD + '.addNote(@customer.LegacyCustomerNote)', 'public void addNote');

// ---------- tests
f = TST + 'order/OrderServiceTest.java';
const OST = '@order.OrderServiceTest';
T(f, OST, 'class OrderServiceTest');
F(f, OST + '.repo', 'private final OrderRepository repo');
F(f, OST + '.customers', 'private final CustomerService customers');
F(f, OST + '.service', 'private OrderService service;');
M(f, OST + '.setUp()', 'void setUp()');
M(f, OST + '.findsOrder()', 'void findsOrder()');
M(f, OST + '.listsByEmail()', 'void listsByEmail()');
f = TST + 'order/OrderControllerTest.java';
T(f, '@order.OrderControllerTest', 'class OrderControllerTest');
M(f, '@order.OrderControllerTest.getsOrder()', 'void getsOrder()');
f = TST + 'customer/CustomerServiceTest.java';
T(f, '@customer.CustomerServiceTest', 'class CustomerServiceTest');
M(f, '@customer.CustomerServiceTest.registersCustomer()', 'void registersCustomer()');

// ---------- tables (file/line = entity declaration)
function table(name, entity, file, marker) {
  nodes.push({ id: 'table:' + name, kind: 'Table', layer: 'Table', name, cls: entity, ns: '', file, line: lineOf(file, marker),
    route: null, role: null, summary: `Table ${name} (entity ${entity})` });
}
table('orders', 'Order', SRC + 'order/Order.java', 'public class Order extends');
table('OrderLine', 'OrderLine', SRC + 'order/OrderLine.java', 'public class OrderLine');
table('customers', 'Customer', SRC + 'customer/Customer.java', 'public class Customer extends');
table('products', 'Product', SRC + 'catalog/Product.java', 'public class Product extends');
table('categories', 'Category', SRC + 'catalog/Category.java', 'public class Category extends');
table('customer_notes', 'LegacyCustomerNote', SRC + 'customer/LegacyCustomerNote.java', 'public class LegacyCustomerNote');
// SQL-only table: no entity. DESIGN.md does not define it (open point).
const V1 = 'src/main/resources/db/migration/V1__init.sql';
nodes.push({ id: 'table:audit_log', kind: 'Table', layer: 'Table', name: 'audit_log', file: V1, line: lineOf(V1, 'CREATE TABLE audit_log'), open: 'OP-sql-only-table' });
for (const p of ['calc_order_total', 'purge_stock', 'recalc_stock'])
  nodes.push({ id: 'db:proc:' + p, kind: 'Procedure', layer: 'Procedure', name: p, cls: 'StoredProcedure', ns: 'db', route: null, role: null });

// ---------- closed generic nodes
function closed(id, repoId, method, repoFile, repoMarker, open) {
  const cls = x(repoId);
  const n = { id: x(id), kind: 'Method', layer: 'Repository', name: method, cls, ns: cls.slice(0, cls.lastIndexOf('.')),
    file: repoFile, line: lineOf(repoFile, repoMarker), route: null, role: 'closed-generic' };
  if (open) n.open = open;
  nodes.push(n);
}
const CR = 'org.springframework.data.repository.CrudRepository<com.acme.shop.customer.Customer, java.lang.Long>';
const JR = 'org.springframework.data.jpa.repository.JpaRepository<com.acme.shop.order.Order, java.lang.Long>';
const crF = SRC + 'customer/CustomerRepository.java', orF = SRC + 'order/OrderRepository.java';
closed(CR + '.save(S)', '@customer.CustomerRepository', 'save', crF, 'public interface CustomerRepository');
closed(CR + '.findById(ID)', '@customer.CustomerRepository', 'findById', crF, 'public interface CustomerRepository', 'OP-closed-decl');
for (const m of [['save', 'S'], ['findById', 'ID'], ['deleteById', 'ID'], ['findAll', '']])
  closed(JR + `.${m[0]}(${m[1]})`, '@order.OrderRepository', m[0], orF, 'public interface OrderRepository', 'OP-closed-decl');

// ---------- contains edges (Type -> member, Type -> nested type, Enum -> EnumMember)
const typeIds = new Set(nodes.filter(n => n.kind === 'Type' || n.kind === 'Enum').map(n => n.id));
for (const n of nodes) {
  if (['Method', 'Field', 'Constant', 'Property', 'EnumMember'].includes(n.kind) && n.role !== 'closed-generic') edges.push({ from: n.cls, to: n.id, type: 'contains' });
  if (n.kind === 'Type' || n.kind === 'Enum') {
    const parent = n.id.slice(0, n.id.lastIndexOf('.'));
    if (typeIds.has(parent)) edges.push({ from: parent, to: n.id, type: 'contains' });
  }
}

// ---------- calls
const OS = '@order.OrderService', OI = IMPL, OR = '@order.OrderRepository';
const oc = n => OC + '.' + n;
E(oc('get(java.lang.Long)'), OS + '.find(java.lang.Long)', 'calls');
E(oc('get(java.lang.Long)'), '@order.OrderDto.of(@order.Order)', 'calls');
E(oc('getByRef(java.lang.String)'), OS + '.find(java.lang.String)', 'calls');
E(oc('getByRef(java.lang.String)'), '@order.OrderDto.of(@order.Order)', 'calls');
E(oc('recent()'), OS + '.recent()', 'calls');
E(oc('recent()'), '@order.OrderDto.of(@order.Order)', 'calls', 'OP-method-ref');
E(oc('search(java.lang.String)'), OS + '.byEmail(java.lang.String)', 'calls');
E(oc('total(java.lang.Long)'), OS + '.totalOf(java.lang.Long)', 'calls');
E(oc('create(@order.Order)'), OS + '.create(@order.Order)', 'calls');
E(oc('create(@order.Order)'), '@order.OrderDto.of(@order.Order)', 'calls');
E(oc('delete(java.lang.Long)'), OS + '.remove(java.lang.Long)', 'calls');
const oi = n => OI + '.' + n;
E(oi('find(java.lang.String)'), oi('find(java.lang.Long)'), 'calls');
E(oi('create(@order.Order)'), '@customer.CustomerService.touch(java.lang.Long)', 'calls');
E(oi('create(@order.Order)'), '@order.Order.getCustomer()', 'calls');
E(oi('create(@order.Order)'), '@common.BaseEntity.getId()', 'calls');
E(oi('create(@order.Order)'), '@order.OrderNotifier.notifyCreated(@order.Order)', 'calls');
E(oi('byEmail(java.lang.String)'), OR + '.findByCustomerEmail(java.lang.String)', 'calls');
E(oi('byEmailNative(java.lang.String)'), OR + '.nativeByEmail(java.lang.String)', 'calls');
E(oi('open()'), OR + '.findOpen(@order.OrderStatus)', 'calls');
E(oi('countOpen()'), OR + '.countByStatus(@order.OrderStatus)', 'calls');
E(oi('purge()'), OR + '.deleteByStatus(@order.OrderStatus)', 'calls');
E(oi('recent()'), '@util.Strings.blank(int)', 'calls');
E(oi('totalOf(java.lang.Long)'), OR + '.calcTotal(java.lang.Long)', 'calls');
E(oi('close(java.lang.Long)'), OR + '.updateStatus(java.lang.Long,@order.OrderStatus)', 'calls');
E(oi('describe(@order.Order)'), '@util.Fmt.of(@order.Order)', 'calls');
E(oi('describe(@order.Order)'), '@util.Fmt.of(@customer.Customer)', 'calls');
E(oi('describe(@order.Order)'), '@util.Fmt.of(int)', 'calls');
E(oi('describe(@order.Order)'), '@order.Order.getCustomer()', 'calls');
E(oi('describe(@order.Order)'), '@order.Order.getLines()', 'calls');
E(oi('describe(@order.Order)'), '@util.Strings.join(java.lang.String,java.lang.String[])', 'calls');
E(oi('describe(@order.Order)'), '@order.OrderNotifier.notifyCreated(@order.Order)', 'calls');
E(oi('summaries()'), oi('toSummary(@order.Order)'), 'calls', 'OP-method-ref');
E(oi('broadcast()'), oi('recent()'), 'calls');
E(oi('broadcast()'), '@order.OrderNotifier.notifyCreated(@order.Order)', 'calls');
E(oi('toSummary(@order.Order)'), oi('Totals.add(java.math.BigDecimal)'), 'calls');
E(oi('toSummary(@order.Order)'), oi('Totals.sum()'), 'calls');
E(oi('toSummary(@order.Order)'), '@order.OrderLine.getPrice()', 'calls');
E(oi('toSummary(@order.Order)'), '@common.BaseEntity.getId()', 'calls');
E(oi('toSummary(@order.Order)'), '@order.Order.getStatus()', 'calls');
E(oi('toSummary(@order.Order)'), '@order.Order.getLines()', 'calls');
E('@order.OrderNotifier.notifyCreated(@order.Order)', '@order.Order.getStatus()', 'calls');
E('@order.OrderNotifier.notifyCreated(@order.Order)', '@order.OrderStatus.isTerminal()', 'calls');
E('@order.OrderNotifier.notifyCreated(@order.Order)', '@util.Fmt.of(@order.Order)', 'calls');
E('@util.Fmt.of(@order.Order)', '@common.BaseEntity.getId()', 'calls');
E('@order.OrderDto.of(@order.Order)', '@common.BaseEntity.getId()', 'calls');
E('@order.OrderDto.of(@order.Order)', '@order.Order.getStatus()', 'calls');
E(CC + '.get(java.lang.Long)', '@customer.CustomerService.find(java.lang.Long)', 'calls');
E(CC + '.register(java.lang.String)', '@customer.CustomerService.register(java.lang.String)', 'calls');
E(CI + '.touch(java.lang.Long)', CI + '.find(java.lang.Long)', 'calls');
E(CI + '.exists(java.lang.String)', '@customer.CustomerRepository.findByEmail(java.lang.String)', 'calls');
E(PS + '.require(java.lang.Long)', '@common.AbstractCrudService.require(java.lang.Long)', 'calls');
E(PS + '.bySku(java.lang.String)', '@catalog.ProductRepository.findBySku(java.lang.String)', 'calls');
E('@common.AbstractCrudService.require(java.lang.Long)', '@common.AbstractCrudService.repository()', 'calls');
E('@common.AbstractCrudService.require(java.lang.Long)', '@common.AbstractCrudService.label()', 'calls');
E(HC + '.orders()', OS + '.recent()', 'calls');
E('@jobs.ReportJob.nightly()', OS + '.purge()', 'calls');
E('@jobs.ReportJob.nightly()', '@dao.StockDao.purge(int)', 'calls');
E('@jobs.OrderEventListener.onMessage(java.lang.String)', OS + '.find(java.lang.Long)', 'calls');
E('@jobs.OrderEventListener.onSummary(@order.OrderSummary)', OS + '.countOpen()', 'calls');
E('@jobs.StartupRunner.run(java.lang.String[])', OS + '.countOpen()', 'calls');
E(OST + '.setUp()', OI + '..ctor(@order.OrderRepository,@customer.CustomerService)', 'calls');
E(OST + '.findsOrder()', OS + '.find(java.lang.Long)', 'calls');
E(OST + '.listsByEmail()', OR + '.findByCustomerEmail(java.lang.String)', 'calls');
E(OST + '.listsByEmail()', OS + '.byEmail(java.lang.String)', 'calls');
E('@order.OrderControllerTest.getsOrder()', OC + '..ctor(@order.OrderService)', 'calls');
E('@order.OrderControllerTest.getsOrder()', OC + '.get(java.lang.Long)', 'calls');
E('@order.OrderControllerTest.getsOrder()', OS + '.find(java.lang.Long)', 'calls');
E('@customer.CustomerServiceTest.registersCustomer()', '@customer.CustomerService.register(java.lang.String)', 'calls');
const cl = (c, m) => c + '.' + m;
E(CI + '.find(java.lang.Long)', cl(CR, 'findById(ID)'), 'calls', 'OP-closed-decl');
E(CI + '.register(java.lang.String)', cl(CR, 'save(S)'), 'calls');
E(CI + '.touch(java.lang.Long)', cl(CR, 'save(S)'), 'calls');
E(oi('find(java.lang.Long)'), cl(JR, 'findById(ID)'), 'calls', 'OP-closed-decl');
E(oi('create(@order.Order)'), cl(JR, 'save(S)'), 'calls', 'OP-closed-decl');
E(oi('remove(java.lang.Long)'), cl(JR, 'deleteById(ID)'), 'calls', 'OP-closed-decl');
E(oi('recent()'), cl(JR, 'findAll()'), 'calls', 'OP-closed-decl');
E(oi('summaries()'), cl(JR, 'findAll()'), 'calls', 'OP-closed-decl');
E(OST + '.findsOrder()', cl(JR, 'findById(ID)'), 'calls', 'OP-closed-decl');

// ---------- implements
for (const [sig] of implSigs) E(oi(sig), OS + '.' + sig, 'implements');
for (const s of ['find(java.lang.Long)', 'register(java.lang.String)', 'touch(java.lang.Long)', 'exists(java.lang.String)'])
  E(CI + '.' + s, '@customer.CustomerService.' + s, 'implements');
for (const s of ['get(java.lang.Long)', 'register(java.lang.String)']) E(CC + '.' + s, '@customer.CustomerApi.' + s, 'implements');
for (const s of ['repository()', 'label()', 'require(java.lang.Long)']) E(PS + '.' + s, '@common.AbstractCrudService.' + s, 'implements');

// ---------- persistence
const ORD = 'table:orders', CUS = 'table:customers', PRO = 'table:products', LIN = 'table:OrderLine', NOTE = 'table:customer_notes';
E(OR + '.findByCustomerEmail(java.lang.String)', ORD, 'reads');
E(OR + '.countByStatus(@order.OrderStatus)', ORD, 'reads');
E(OR + '.deleteByStatus(@order.OrderStatus)', ORD, 'writes');
E(OR + '.findOpen(@order.OrderStatus)', ORD, 'reads');
E(OR + '.updateStatus(java.lang.Long,@order.OrderStatus)', ORD, 'writes');
E(OR + '.nativeByEmail(java.lang.String)', ORD, 'reads');
E(OR + '.nativeByEmail(java.lang.String)', CUS, 'reads');
E(OR + '.calcTotal(java.lang.Long)', 'db:proc:calc_order_total', 'executes');
E('@customer.CustomerRepository.findByEmail(java.lang.String)', CUS, 'reads');
E('@catalog.ProductRepository.findBySku(java.lang.String)', PRO, 'reads');
E(cl(CR, 'save(S)'), CUS, 'writes');
E(cl(CR, 'findById(ID)'), CUS, 'reads', 'OP-closed-decl');
E(cl(JR, 'save(S)'), ORD, 'writes', 'OP-closed-decl');
E(cl(JR, 'findById(ID)'), ORD, 'reads', 'OP-closed-decl');
E(cl(JR, 'deleteById(ID)'), ORD, 'writes', 'OP-closed-decl');
E(cl(JR, 'findAll()'), ORD, 'reads', 'OP-closed-decl');
E(RD + '.countOrders(java.lang.String)', ORD, 'reads');
E(RD + '.customerByEmail(java.lang.String)', CUS, 'reads', 'OP-const-sql');
E(RD + '.orderOwners()', ORD, 'reads');
E(RD + '.orderOwners()', CUS, 'reads');
E(RD + '.addLine(java.lang.Long,java.lang.Long)', LIN, 'writes');
E(RD + '.closeOrder(java.lang.Long)', ORD, 'writes');
E(RD + '.audit(java.lang.String)', 'table:audit_log', 'writes', 'OP-sql-only-table');
E(LD + '.save(@order.Order)', ORD, 'writes');
E(LD + '.load(java.lang.Long)', ORD, 'reads');
E(LD + '.customers()', CUS, 'reads');
E(LD + '.activeProducts()', PRO, 'reads');
E(LD + '.addNote(@customer.LegacyCustomerNote)', NOTE, 'writes');
E('@dao.StockDao.purge(int)', 'db:proc:purge_stock', 'executes');
E('@dao.StockDao.recalc(java.lang.Long)', 'db:proc:recalc_stock', 'executes');
for (const [t, id] of [['@order.Order', ORD], ['@order.OrderLine', LIN], ['@customer.Customer', CUS], ['@catalog.Product', PRO],
  ['@catalog.Category', 'table:categories'], ['@customer.LegacyCustomerNote', NOTE]]) E(t, id, 'references');
E(ORD, CUS, 'joins', 'OP-joins');
E(LIN, ORD, 'joins', 'OP-joins');
E(LIN, PRO, 'joins', 'OP-joins');
E('db:proc:calc_order_total', LIN, 'reads', 'OP-proc-tables');
E('db:proc:calc_order_total', ORD, 'writes', 'OP-proc-tables');
E('db:proc:purge_stock', PRO, 'writes', 'OP-proc-tables');
E('db:proc:recalc_stock', LIN, 'reads', 'OP-proc-tables');
E('db:proc:recalc_stock', PRO, 'writes', 'OP-proc-tables');

// ---------- forbidden edges
NE(oc('get(java.lang.Long)'), OI + '.find(java.lang.Long)', 'calls', 'Call goes to the interface method, never to the implementation');
NE(oc('getByRef(java.lang.String)'), OS + '.find(java.lang.Long)', 'calls', 'Wrong overload: the argument is a String');
NE(oc('get(java.lang.Long)'), OS + '.find(java.lang.String)', 'calls', 'Wrong overload: the argument is a Long');
NE(oi('find(java.lang.Long)'), oi('find(java.lang.String)'), 'calls', 'Wrong overload: find(Long) never calls find(String)');
NE(oi('find(java.lang.String)'), OS + '.find(java.lang.String)', 'calls', 'Self call goes to the Long overload only');
NE('@order.OrderNotifier.notifyCreated(@order.Order)', '@util.Fmt.of(@customer.Customer)', 'calls', 'Wrong overload: only of(Order) is called');
NE('@order.OrderNotifier.notifyCreated(@order.Order)', '@util.Fmt.of(int)', 'calls', 'Wrong overload: only of(Order) is called');
NE(CC + '.get(java.lang.Long)', CI + '.find(java.lang.Long)', 'calls', 'Interface call must not jump to the implementation');
NE(CC + '.register(java.lang.String)', CI + '.register(java.lang.String)', 'calls', 'Interface call must not jump to the implementation');
NE('@jobs.ReportJob.nightly()', OI + '.purge()', 'calls', 'Interface call must not jump to the implementation');
NE('@jobs.OrderEventListener.onMessage(java.lang.String)', OI + '.find(java.lang.Long)', 'calls', 'Interface call must not jump to the implementation');
NE('@jobs.StartupRunner.run(java.lang.String[])', OI + '.countOpen()', 'calls', 'Interface call must not jump to the implementation');
NE(HC + '.orders()', OI + '.recent()', 'calls', 'Interface call must not jump to the implementation');
NE(oi('create(@order.Order)'), CI + '.touch(java.lang.Long)', 'calls', 'Interface call must not jump to the implementation');
NE(OST + '.findsOrder()', OI + '.find(java.lang.Long)', 'calls', 'Variable type is the interface OrderService');
NE(OS + '.find(java.lang.Long)', oi('find(java.lang.Long)'), 'implements', 'Direction: the implementation points to the interface');
NE(oi('find(java.lang.String)'), OS + '.find(java.lang.Long)', 'implements', 'Wrong overload');
NE(oi('find(java.lang.Long)'), OS + '.find(java.lang.String)', 'implements', 'Wrong overload');
NE(OR + '.findOpen(@order.OrderStatus)', CUS, 'reads', 'JPQL names only entity Order');
NE(OR + '.countByStatus(@order.OrderStatus)', PRO, 'reads', 'Repository of one entity must not read the table of another');
NE(OR + '.findByCustomerEmail(java.lang.String)', PRO, 'reads', 'Repository of one entity must not read the table of another');
NE(OR + '.calcTotal(java.lang.Long)', ORD, 'writes', 'A procedure call has no direct table edge; the procedure node carries it');
NE('@customer.CustomerRepository.findByEmail(java.lang.String)', ORD, 'reads', 'Repository of one entity must not read the table of another');
NE('@catalog.ProductRepository.findBySku(java.lang.String)', ORD, 'reads', 'Repository of one entity must not read the table of another');
NE(cl(CR, 'save(S)'), ORD, 'writes', 'Closed generic node only touches its own entity table');
NE(cl(CR, 'findById(ID)'), ORD, 'reads', 'Closed generic node only touches its own entity table');
for (const t of [ORD, CUS, PRO, LIN, 'table:audit_log']) {
  NE(RD + '.dump(java.lang.String)', t, 'reads', 'Dynamic SQL built from a variable gives no table edge');
  NE(RD + '.dump(java.lang.String)', t, 'writes', 'Dynamic SQL built from a variable gives no table edge');
}
NE(RD + '.countOrders(java.lang.String)', CUS, 'reads', 'The literal names only table orders');
NE(RD + '.addLine(java.lang.Long,java.lang.Long)', ORD, 'writes', 'The literal inserts into order_line only');
NE(RD + '.addLine(java.lang.Long,java.lang.Long)', ORD, 'reads', 'The literal inserts into order_line only');
NE(RD + '.audit(java.lang.String)', ORD, 'writes', 'The literal inserts into audit_log only');
NE(LD + '.save(@order.Order)', CUS, 'writes', 'persist(order) touches the Order table only');
NE(LD + '.addNote(@customer.LegacyCustomerNote)', ORD, 'writes', 'persist(note) touches customer_notes only');
NE('@dao.StockDao.purge(int)', PRO, 'writes', 'A procedure call has no direct table edge; the procedure node carries it');
NE('@dao.StockDao.recalc(java.lang.Long)', PRO, 'writes', 'A procedure call has no direct table edge; the procedure node carries it');
NE('@order.OrderDto.of(@order.Order)', '@order.OrderDto.setId(java.lang.Long)', 'calls', 'Lombok member: no node, no edge');
NE('@order.OrderControllerTest.getsOrder()', '@order.OrderDto.getId()', 'calls', 'Lombok getter: no node, no edge');
NE('@util.Fmt.of(@customer.Customer)', '@customer.Customer.getEmail()', 'calls', 'Lombok getter: no node, no edge');
NE(CI + '.register(java.lang.String)', '@customer.Customer.setEmail(java.lang.String)', 'calls', 'Lombok setter: no node, no edge');
NE(CI + '.touch(java.lang.Long)', '@customer.Customer.setLastSeen(java.time.Instant)', 'calls', 'Lombok setter: no node, no edge');
NE('@customer.CustomerServiceTest.registersCustomer()', CI + '..ctor(@customer.CustomerRepository)', 'calls', 'Lombok constructor: no node, no edge');
NE(oi('find(java.lang.String)'), 'java.lang.Long.valueOf(java.lang.String)', 'calls', 'JDK call: no edge');
NE(CI + '.touch(java.lang.Long)', 'java.time.Instant.now()', 'calls', 'JDK call: no edge');
NE(oi('describe(@order.Order)'), 'java.lang.Runnable.run()', 'calls', 'JDK call: no edge');
NE(oi('describe(@order.Order)'), IMPL + '.run()', 'calls', 'The anonymous class has no node; its calls belong to describe');
NE(oi('broadcast()'), 'java.lang.Iterable.forEach(java.util.function.Consumer)', 'calls', 'JDK call: no edge');
NE(oi('describe(@order.Order)'), OI + '.Totals.add(java.math.BigDecimal)', 'calls', 'describe never uses Totals');
NE(IMPL, OI + '.Totals.add(java.math.BigDecimal)', 'contains', 'A nested member belongs to the nested type, not to the outer type');
NE('@order.Order', 'table:Order', 'references', 'Table name is the @Table value orders');
NE('@common.Address', 'table:Address', 'references', 'An @Embeddable has no table');
NE('@common.BaseEntity', 'table:BaseEntity', 'references', 'A @MappedSuperclass has no table');
NE('@catalog.Category', 'table:Category', 'references', 'Table name is the @Table value categories');
NE('@customer.LegacyCustomerNote', 'table:LegacyCustomerNote', 'references', 'Table name is the @Table value customer_notes');
NE('@order.OrderLine', 'table:order_line', 'references', 'Without @Table the table id is the entity name OrderLine');
NE(CC + '.get(java.lang.Long)', '@customer.CustomerApi.get(java.lang.Long)', 'calls', 'implements edge only; no calls edge to the own interface');
NE('@order.OrderStatus.OPEN', '@order.OrderStatus', 'contains', 'Direction: Enum contains EnumMember');

// ---------- forbidden nodes
NN('table:Order', 'Table name is the @Table value orders, not the entity name');
NN('table:Orders', 'Table node name is written as in @Table');
NN('table:Address', '@Embeddable has no table');
NN('table:BaseEntity', '@MappedSuperclass has no table');
NN('table:Category', 'Table name is the @Table value categories');
NN('table:Customer', 'Table name is the @Table value customers');
NN('table:LegacyCustomerNote', 'Table name is the @Table value customer_notes');
NN('table:order_line', 'Without @Table the table id is the entity name OrderLine');
NN('table:OrderDto', 'A DTO has no table');
NN('table:OrderSummary', 'A record DTO has no table');
NN('@order.OrderDto.getId()', 'Lombok member: not in source');
NN('@order.OrderDto.setId(java.lang.Long)', 'Lombok member: not in source');
NN('@customer.Customer.getEmail()', 'Lombok member: not in source');
NN('@customer.Customer.setEmail(java.lang.String)', 'Lombok member: not in source');
NN('@customer.Customer.setLastSeen(java.time.Instant)', 'Lombok member: not in source');
NN('@customer.CustomerServiceImpl..ctor(@customer.CustomerRepository)', 'Lombok constructor: not in source');
NN(IMPL + '.run()', 'Anonymous classes get no node');
NN(IMPL + '.1', 'Anonymous classes get no node');
NN(IMPL + '.1.run()', 'Anonymous classes get no node');
NN('@order.OrderDto..ctor()', 'No constructor is declared in source', 'OP-implicit-ctor');
NN('@order.OrderSummary..ctor(java.lang.Long,java.lang.String,java.math.BigDecimal)', 'The canonical record constructor is not declared in source', 'OP-implicit-ctor');
NN('@order.OrderServiceImpl.Totals..ctor()', 'No constructor is declared in source', 'OP-implicit-ctor');
NN('db:proc:dump', 'No procedure of this name exists');

const prefixes = ['java.', 'javax.', 'jakarta.', 'org.junit.', 'org.mockito.', 'lombok.', 'org.springframework.data.jpa.repository.JpaRepository<T'];

notes.push(
  'A node field that is absent from an expected node is not checked. A field with the value null must be null.',
  'Items with an "open" tag test a point that DESIGN.md does not define. FixtureGoldenTest reports them in their own group and fails on them only with -Dgolden.open=true.',
  'Method nodes in the expected file avoid parameter types that come from Spring or from type variables, because DESIGN.md does not say how to write them without jars (see README open points).',
  'Reads/writes edges from a Spring Data method to its table follow the method name prefix (find/count/exists/get/read = reads; delete/remove/save = writes). DESIGN.md says only "Method -> Table".'
);

const out = { nodes, edges, forbiddenEdges: fEdges, forbiddenNodes: fNodes, forbiddenNodePrefixes: prefixes, notes };
fs.writeFileSync(path.join(__dirname, '..', 'shop-app.expected.json'), JSON.stringify(out, null, 1) + '\n');
const dupes = nodes.map(n => n.id).filter((id, i, a) => a.indexOf(id) !== i);
if (dupes.length) throw new Error('duplicate ids: ' + dupes);
const byType = {}; edges.forEach(e => byType[e.type] = (byType[e.type] || 0) + 1);
console.log('nodes', nodes.length, 'edges', edges.length, JSON.stringify(byType), 'forbiddenEdges', fEdges.length, 'forbiddenNodes', fNodes.length);
