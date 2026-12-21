CREATE TABLE category_complements (
    category_id            UUID NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    complement_category_id UUID NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    display_order          INT  NOT NULL DEFAULT 0,
    PRIMARY KEY (category_id, complement_category_id)
);