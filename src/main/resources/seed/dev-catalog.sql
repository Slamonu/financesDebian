-- Default product catalog for local testing (issue #73).
--
-- Loaded only by the local H2 app, after data.sql, through
-- spring.sql.init.data-locations in src/main/resources/application.properties.
-- Tests load data.sql only, and production (PostgreSQL + Flyway) never runs this file.
--
-- Everything belongs to the seeded test user (USERS.ID = 1, test@example.com).
-- No explicit IDs are used: rows take the next identity value and reference
-- each other by name, so the catalog never collides with rows created later
-- through the API.
--
-- Products, categories and prices come from real receipts imported during testing;
-- product names are generic and prices are the shelf price seen on the receipt.

-- Expense root categories (Supermercado, Refeições and Transporte already exist in data.sql)
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Casa e bricolage', 'EXPENSE', 1, NULL);
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Eletrónica e eletrodomésticos', 'EXPENSE', 1, NULL);
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Desporto', 'EXPENSE', 1, NULL);
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Beleza', 'EXPENSE', 1, NULL);
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Vestuário', 'EXPENSE', 1, NULL);
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Saúde', 'EXPENSE', 1, NULL);
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID) VALUES ('Papelaria', 'EXPENSE', 1, NULL);

-- Expense subcategories
INSERT INTO FINANCE_CATEGORY (NAME, TYPE, USER_ID, PARENT_CATEGORY_ID)
SELECT s.NAME, 'EXPENSE', 1, r.ID
FROM (VALUES
    ('Supermercado', 'Frutas e legumes'),
    ('Supermercado', 'Carne e peixe'),
    ('Supermercado', 'Laticínios e ovos'),
    ('Supermercado', 'Mercearia'),
    ('Supermercado', 'Bebidas'),
    ('Supermercado', 'Snacks e doces'),
    ('Supermercado', 'Congelados'),
    ('Supermercado', 'Higiene pessoal'),
    ('Supermercado', 'Depósitos e taxas'),
    ('Supermercado', 'Limpeza'),
    ('Supermercado', 'Refeições prontas'),
    ('Supermercado', 'Padaria e pastelaria'),
    ('Refeições', 'Sobremesas e gelados'),
    ('Refeições', 'Comida'),
    ('Refeições', 'Bebidas e cafés'),
    ('Refeições', 'Embalagens e taxas'),
    ('Transporte', 'Combustível'),
    ('Casa e bricolage', 'Material elétrico'),
    ('Casa e bricolage', 'Cozinha'),
    ('Casa e bricolage', 'Casa de banho'),
    ('Casa e bricolage', 'Piscina'),
    ('Casa e bricolage', 'Jardim'),
    ('Eletrónica e eletrodomésticos', 'Acessórios eletrónicos'),
    ('Eletrónica e eletrodomésticos', 'Eletrodomésticos'),
    ('Desporto', 'Roupa de desporto'),
    ('Desporto', 'Acessórios de desporto'),
    ('Beleza', 'Maquilhagem'),
    ('Beleza', 'Sacos e taxas'),
    ('Vestuário', 'Roupa'),
    ('Vestuário', 'Calçado'),
    ('Vestuário', 'Ajustes de promoção'),
    ('Saúde', 'Medicamentos'),
    ('Papelaria', 'Agendas e cadernos')
) AS s(ROOT_NAME, NAME)
JOIN FINANCE_CATEGORY r
  ON r.USER_ID = 1 AND r.TYPE = 'EXPENSE' AND r.PARENT_CATEGORY_ID IS NULL AND r.NAME = s.ROOT_NAME;

-- Units (un., kg and g already exist in data.sql)
INSERT INTO FINANCE_UNIT (NAME, USER_ID) VALUES ('l', 1);

-- Vendors, one per store
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Continente Ferrara Plaza', '501591109', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Continente Paços de Ferreira', '502011475', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Mercadona Paços de Ferreira', '514038942', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Lidl Penafiel', '503340855', 'Penafiel', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Repsol Paços de Ferreira (E1319)', '502964014', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Repsol Sobrosa-Paredes (E1389)', '507579984', 'Paredes', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Repsol Makro Gaia', '503769959', 'Vila Nova de Gaia', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Worten Ferrara Plaza', '503630330', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Wells Paços de Ferreira', '508037514', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('McDonald''s Ferrara Plaza', '510204546', 'Paços de Ferreira', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Decathlon Matosinhos', '503074586', 'Matosinhos', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Leroy Merlin', '506848558', NULL, 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Fnac', '503952230', NULL, 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Springfield', '501578722', NULL, 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('Farmácia Confiança de Paredes', '508381819', 'Paredes', 1);
INSERT INTO VENDOR (NAME, NIF, LOCATION, USER_ID) VALUES ('KIKO Milano', NULL, NULL, 1);

-- Products: (root category, category, name, unit, default unit price)
INSERT INTO PRODUCT (NAME, CATEGORY_ID, UNIT_ID, DEFAULT_UNIT_PRICE, USER_ID)
SELECT s.NAME, c.ID, u.ID, s.PRICE, 1
FROM (VALUES
    ('Supermercado', 'Bebidas', 'Bebida ananás e coco', 'un.', 1.5000),
    ('Supermercado', 'Bebidas', 'Bebida proteica manga e maracujá', 'un.', 1.7500),
    ('Supermercado', 'Bebidas', 'Bebida proteica mirtilo', 'un.', 1.7500),
    ('Supermercado', 'Bebidas', 'Bebida proteica morango', 'un.', 1.7500),
    ('Supermercado', 'Bebidas', 'Gasosa 1,5 L', 'un.', 0.5500),
    ('Supermercado', 'Bebidas', 'Schweppes tónica limão 1 L', 'un.', 1.6900),
    ('Supermercado', 'Carne e peixe', 'Panados de frango', 'un.', 4.0700),
    ('Supermercado', 'Carne e peixe', 'Peito de frango do campo', 'un.', 4.1200),
    ('Supermercado', 'Congelados', 'Douradinhos Iglo 840 g', 'un.', 8.9900),
    ('Supermercado', 'Congelados', 'Ervilhas 1 kg', 'un.', 1.4900),
    ('Supermercado', 'Depósitos e taxas', 'Depósito de embalagem', 'un.', 0.1000),
    ('Supermercado', 'Frutas e legumes', 'Ameixa 500 g', 'un.', 1.4900),
    ('Supermercado', 'Frutas e legumes', 'Ananás cortado', 'un.', 3.7400),
    ('Supermercado', 'Frutas e legumes', 'Banana', 'kg', 1.2900),
    ('Supermercado', 'Frutas e legumes', 'Clementina 1 kg', 'un.', 2.2900),
    ('Supermercado', 'Frutas e legumes', 'Maçã Golden', 'un.', 1.6900),
    ('Supermercado', 'Frutas e legumes', 'Maçã Pink Lady', 'kg', 2.9900),
    ('Supermercado', 'Frutas e legumes', 'Melancia', 'un.', 4.0800),
    ('Supermercado', 'Frutas e legumes', 'Melão branco', 'un.', 2.4100),
    ('Supermercado', 'Frutas e legumes', 'Mirtilos 500 g', 'un.', 6.6500),
    ('Supermercado', 'Frutas e legumes', 'Nectarina', 'kg', 3.9900),
    ('Supermercado', 'Frutas e legumes', 'Pimento tricolor', 'un.', 3.5300),
    ('Supermercado', 'Frutas e legumes', 'Romã', 'kg', 3.0000),
    ('Supermercado', 'Frutas e legumes', 'Tangerina', 'kg', 2.3500),
    ('Supermercado', 'Frutas e legumes', 'Uva branca sem grainha', 'un.', 3.0500),
    ('Supermercado', 'Higiene pessoal', 'Desodorizante Axe Apollo 150 ml', 'un.', 3.8900),
    ('Supermercado', 'Higiene pessoal', 'Gel de banho coco', 'un.', 1.6000),
    ('Supermercado', 'Higiene pessoal', 'Gel de banho romã', 'un.', 1.6000),
    ('Supermercado', 'Higiene pessoal', 'Pasta de dentes Colgate Total 2x75 ml', 'un.', 4.4200),
    ('Supermercado', 'Higiene pessoal', 'Recarga de sabonete Dermo', 'un.', 1.3500),
    ('Supermercado', 'Laticínios e ovos', 'Bífidus cremoso tropical 0%', 'un.', 1.3000),
    ('Supermercado', 'Laticínios e ovos', 'Flan proteico', 'un.', 2.2500),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte bífidus fibras e cereais', 'un.', 1.3000),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte grego Mythos natural 1 kg', 'un.', 2.2900),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte grego natural light', 'un.', 2.3500),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte líquido frutos silvestres 0%', 'un.', 1.3500),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte líquido kiwi e framboesa 0%', 'un.', 1.3500),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte líquido morango e banana 0%', 'un.', 1.3500),
    ('Supermercado', 'Laticínios e ovos', 'Iogurte proteico frutas 8x125 g', 'un.', 3.2900),
    ('Supermercado', 'Laticínios e ovos', 'Iogurtes 0% sabores (8 un.)', 'un.', 1.5000),
    ('Supermercado', 'Laticínios e ovos', 'Leite magro 1 L', 'un.', 0.9000),
    ('Supermercado', 'Laticínios e ovos', 'Natillas proteicas chocolate', 'un.', 1.9500),
    ('Supermercado', 'Limpeza', 'Amaciador de roupa talco', 'un.', 1.8000),
    ('Supermercado', 'Mercearia', 'Arroz agulha', 'un.', 1.2000),
    ('Supermercado', 'Mercearia', 'Arroz vaporizado', 'un.', 1.3500),
    ('Supermercado', 'Mercearia', 'Atum natural (4 latas)', 'un.', 3.5500),
    ('Supermercado', 'Mercearia', 'Cereais Weetabix trigo integral 430 g', 'un.', 3.9400),
    ('Supermercado', 'Mercearia', 'Chocolate de culinária 85%', 'un.', 3.6900),
    ('Supermercado', 'Mercearia', 'Chá Lipton Earl Grey', 'un.', 2.2900),
    ('Supermercado', 'Mercearia', 'Chá Twinings English Breakfast', 'un.', 3.0900),
    ('Supermercado', 'Mercearia', 'Cogumelos laminados (pack 3)', 'un.', 1.8000),
    ('Supermercado', 'Mercearia', 'Cornflakes 0%', 'un.', 1.6500),
    ('Supermercado', 'Mercearia', 'Doce de morango 0% açúcar 280 g', 'un.', 2.9900),
    ('Supermercado', 'Mercearia', 'Espirais de vegetais', 'un.', 1.6000),
    ('Supermercado', 'Mercearia', 'Infusão frutos vermelhos', 'un.', 1.5900),
    ('Supermercado', 'Mercearia', 'Ketchup Calvé 550 g', 'un.', 2.5900),
    ('Supermercado', 'Mercearia', 'Patê de frango', 'un.', 2.1500),
    ('Supermercado', 'Mercearia', 'Salsichas Frankfurt (lata)', 'un.', 0.9500),
    ('Supermercado', 'Padaria e pastelaria', 'Pão integral', 'un.', 0.9000),
    ('Supermercado', 'Refeições prontas', 'Costelinha assada', 'un.', 12.0000),
    ('Supermercado', 'Refeições prontas', 'Costelinha assada (meia)', 'un.', 6.5000),
    ('Supermercado', 'Refeições prontas', 'Filetes de pescada caseiros', 'un.', 5.3000),
    ('Supermercado', 'Refeições prontas', 'Frango assado', 'un.', 6.0000),
    ('Supermercado', 'Refeições prontas', 'Gnocchi frango e vegetais', 'un.', 3.0000),
    ('Supermercado', 'Refeições prontas', 'Nuggets de frango', 'un.', 2.9000),
    ('Supermercado', 'Refeições prontas', 'Recheio de kebab de frango', 'un.', 3.2500),
    ('Supermercado', 'Refeições prontas', 'Salteado de vegetais assados', 'un.', 1.7000),
    ('Supermercado', 'Refeições prontas', 'Vegetais grelhados', 'un.', 1.5500),
    ('Supermercado', 'Refeições prontas', 'À moda da casa', 'un.', 2.9000),
    ('Supermercado', 'Snacks e doces', 'Barritas proteicas chocolate', 'un.', 3.6000),
    ('Supermercado', 'Snacks e doces', 'Batata frita light', 'un.', 1.3000),
    ('Supermercado', 'Snacks e doces', 'Batatas fritas campestres', 'un.', 1.1500),
    ('Supermercado', 'Snacks e doces', 'Bolacha Maria', 'un.', 1.6500),
    ('Supermercado', 'Snacks e doces', 'Bolachas digestive aveia e chocolate', 'un.', 1.8500),
    ('Supermercado', 'Snacks e doces', 'Bolachas tostadas', 'un.', 1.6500),
    ('Supermercado', 'Snacks e doces', 'Chocobuns', 'un.', 1.8000),
    ('Supermercado', 'Snacks e doces', 'Pastilhas de hortelã (caixa)', 'un.', 2.1000),
    ('Supermercado', 'Snacks e doces', 'Puré de fruta laranja e bolacha', 'un.', 0.7000),
    ('Refeições', 'Bebidas e cafés', 'Café', 'un.', 0.9500),
    ('Refeições', 'Bebidas e cafés', 'Cola 330 ml', 'un.', 1.9500),
    ('Refeições', 'Bebidas e cafés', 'Fino (cerveja)', 'un.', 1.2500),
    ('Refeições', 'Bebidas e cafés', 'Água 1 L', 'un.', 1.9000),
    ('Refeições', 'Comida', 'Azeitonas', 'un.', 1.3000),
    ('Refeições', 'Comida', 'Bife de novilho', 'un.', 14.5000),
    ('Refeições', 'Comida', 'Carne (prato)', 'un.', 14.5000),
    ('Refeições', 'Comida', 'Pizza grande Estilo Italiano bacon crispy', 'un.', 15.9500),
    ('Refeições', 'Comida', 'Pão e broa', 'un.', 0.6000),
    ('Refeições', 'Comida', 'Vitela assada', 'un.', 16.5000),
    ('Refeições', 'Embalagens e taxas', 'Embalagem take-away', 'un.', 1.5000),
    ('Refeições', 'Sobremesas e gelados', 'Taça de gelado', 'un.', 8.0000),
    ('Transporte', 'Combustível', 'Gasolina 95', 'l', 1.8190),
    ('Transporte', 'Combustível', 'Gasolina 98', 'l', 1.9390),
    ('Casa e bricolage', 'Casa de banho', 'Balança de casa de banho Scale 500', 'un.', 13.0000),
    ('Casa e bricolage', 'Cozinha', 'Rolo da massa de silicone', 'un.', 7.0000),
    ('Casa e bricolage', 'Jardim', 'Luvas de jardinagem', 'un.', 2.5900),
    ('Casa e bricolage', 'Material elétrico', 'Extensão elétrica 5 tomadas 3 m', 'un.', 9.9900),
    ('Casa e bricolage', 'Material elétrico', 'Pilhas (conjunto de 4)', 'un.', 3.9900),
    ('Casa e bricolage', 'Piscina', 'Areia de sílica 25 kg', 'un.', 7.4900),
    ('Casa e bricolage', 'Piscina', 'Cloro rápido granulado 2 kg', 'un.', 14.5900),
    ('Eletrónica e eletrodomésticos', 'Acessórios eletrónicos', 'Cabo coaxial de antena', 'un.', 14.9900),
    ('Eletrónica e eletrodomésticos', 'Eletrodomésticos', 'Jarro elétrico Bosch TWK4M223', 'un.', 49.9900),
    ('Desporto', 'Acessórios de desporto', 'Bolsa de cinto para smartphone', 'un.', 7.9000),
    ('Desporto', 'Roupa de desporto', 'Boné de fitness', 'un.', 9.9000),
    ('Desporto', 'Roupa de desporto', 'Meias de corrida Run900', 'un.', 8.9000),
    ('Desporto', 'Roupa de desporto', 'Top de corrida Run 500', 'un.', 14.9000),
    ('Beleza', 'Maquilhagem', 'KIKO Matte Diaries Old Glory', 'un.', 8.9900),
    ('Beleza', 'Maquilhagem', 'KIKO Matte Diaries Sketch & Draw', 'un.', 11.9900),
    ('Beleza', 'Maquilhagem', 'KIKO Matte Diaries Tint', 'un.', 14.9900),
    ('Beleza', 'Maquilhagem', 'KIKO Matte Diaries Unlimited', 'un.', 16.9900),
    ('Beleza', 'Sacos e taxas', 'Saco de compras', 'un.', 0.1500),
    ('Vestuário', 'Ajustes de promoção', 'Ajuste de promoção', 'un.', 0.1500),
    ('Vestuário', 'Calçado', 'Sapatos drivers', 'un.', 24.9900),
    ('Vestuário', 'Roupa', 'Calças chino', 'un.', 29.9900),
    ('Vestuário', 'Roupa', 'Camisola (jersey)', 'un.', 27.9900),
    ('Papelaria', 'Agendas e cadernos', 'Agenda 2026', 'un.', 6.4500)
) AS s(ROOT_NAME, CATEGORY_NAME, NAME, UNIT_NAME, PRICE)
JOIN FINANCE_CATEGORY r
  ON r.USER_ID = 1 AND r.TYPE = 'EXPENSE' AND r.PARENT_CATEGORY_ID IS NULL AND r.NAME = s.ROOT_NAME
JOIN FINANCE_CATEGORY c
  ON c.USER_ID = 1 AND c.PARENT_CATEGORY_ID = r.ID AND c.NAME = s.CATEGORY_NAME
JOIN FINANCE_UNIT u
  ON u.USER_ID = 1 AND u.NAME = s.UNIT_NAME;
